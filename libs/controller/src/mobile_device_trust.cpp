#include "mobile_device_trust.h"

#include <nlohmann/json.hpp>
#include <openssl/crypto.h>
#include <openssl/evp.h>
#include <openssl/hpke.h>
#include <openssl/sha.h>

#include <algorithm>
#include <array>
#include <memory>
#include <optional>
#include <stdexcept>
#include <string>
#include <string_view>

namespace crossdesk::mobile_controller {
// The platform must durably save the seed in its secure store before using it.
// A missing seed may be generated on first use; a malformed one must never be
// replaced automatically, since that would invalidate existing pairings.
class DeviceTrustIdentity::Impl {
 public:
  explicit Impl(std::string_view seed) {
    Require(IsHex(seed, 32));
    Secret bytes;
    for (size_t i = 0; i < bytes.value.size(); ++i)
      bytes.value[i] = (Digit(seed[2 * i]) << 4) | Digit(seed[2 * i + 1]);
    key_.reset(EVP_PKEY_new_raw_private_key(EVP_PKEY_ED25519, nullptr,
                                           bytes.value.data(), bytes.value.size()));
    Require(bool(key_));
    std::array<unsigned char, 32> public_key{};
    size_t size = public_key.size();
    Require(EVP_PKEY_get_raw_public_key(key_.get(), public_key.data(), &size) == 1 && size == 32);
    public_key_ = Hex(public_key.data(), public_key.size());
    std::array<unsigned char, SHA256_DIGEST_LENGTH> hash{};
    Require(SHA256(public_key.data(), public_key.size(), hash.data()) != nullptr);
    fingerprint_ = Hex(hash.data(), hash.size());
  }

  static std::string GeneratePrivateKey() {
    Key key(EVP_PKEY_Q_keygen(nullptr, nullptr, "ED25519"), EVP_PKEY_free);
    Require(bool(key));
    Secret bytes;
    size_t size = bytes.value.size();
    Require(EVP_PKEY_get_raw_private_key(key.get(), bytes.value.data(), &size) == 1 && size == 32);
    return Hex(bytes.value.data(), bytes.value.size());
  }

  std::string PairingInfo(const std::string& device_id, const std::string& name) const {
    Require(Label(device_id) && Label(name));
    return nlohmann::json{{"type", "crossdesk-pairing"}, {"version", 1},
        {"public_key", public_key_}, {"device_id", device_id}, {"name", name}}.dump();
  }

  const std::string& Fingerprint() const { return fingerprint_; }

  // nullopt: ordinary control message; empty: unsupported/malformed challenge.
  // No peer-controlled parse or crypto exception may escape a data callback.
  std::optional<std::string> ChallengeResponse(std::string_view data,
      const std::string& device_id, const std::string& name,
      bool windows_unlock) const noexcept {
    if (data.empty() || data.size() > 2048) return std::nullopt;
    try {
      auto message = nlohmann::json::parse(data.begin(), data.end(), nullptr, false);
      if (!message.is_object() || !message.contains("type") ||
          message["type"] != "device_trust_challenge") return std::nullopt;
      if (!message.at("version").is_number_integer() || message.at("version") != 1 ||
          !message.at("nonce").is_string()) return std::string{};
      const auto nonce = message.at("nonce").get<std::string>();
      if (!IsHex(nonce, 32) || !Label(device_id) || !Label(name)) return std::string{};
      const auto transcript = nlohmann::json::array({"crossdesk.device-trust.v1", nonce,
          public_key_, device_id, name}).dump();
      std::unique_ptr<EVP_MD_CTX, decltype(&EVP_MD_CTX_free)> context(EVP_MD_CTX_new(), EVP_MD_CTX_free);
      std::array<unsigned char, 64> signature{};
      size_t size = signature.size();
      Require(context && EVP_DigestSignInit(context.get(), nullptr, nullptr, nullptr, key_.get()) == 1 &&
              EVP_DigestSign(context.get(), signature.data(), &size,
                  reinterpret_cast<const unsigned char*>(transcript.data()), transcript.size()) == 1 && size == 64);
      nlohmann::json proof{{"type", "device_trust_proof"}, {"version", 1}, {"nonce", nonce},
          {"public_key", public_key_}, {"device_id", device_id}, {"name", name},
          {"signature", Hex(signature.data(), signature.size())}};
      if (windows_unlock) proof["windows_unlock_version"] = 2;
      return proof.dump();
    } catch (const std::exception&) { return std::string{}; }
  }

  static bool DecodeHex(std::string_view value, size_t expected_bytes,
                        std::vector<unsigned char>& out) {
    if (!IsHex(value, expected_bytes)) return false;
    out.resize(expected_bytes);
    for (size_t i = 0; i < expected_bytes; ++i) {
      out[i] = static_cast<unsigned char>((Digit(value[2 * i]) << 4) | Digit(value[2 * i + 1]));
    }
    return true;
  }

  static bool VerifyEd25519(std::string_view public_key_hex,
                            std::string_view transcript,
                            std::string_view signature_hex) {
    std::vector<unsigned char> pub, sig;
    if (!DecodeHex(public_key_hex, 32, pub) || !DecodeHex(signature_hex, 64, sig)) {
      return false;
    }
    Key key(EVP_PKEY_new_raw_public_key(EVP_PKEY_ED25519, nullptr, pub.data(), pub.size()),
            EVP_PKEY_free);
    std::unique_ptr<EVP_MD_CTX, decltype(&EVP_MD_CTX_free)> ctx(EVP_MD_CTX_new(), EVP_MD_CTX_free);
    return key && ctx &&
           EVP_DigestVerifyInit(ctx.get(), nullptr, nullptr, nullptr, key.get()) == 1 &&
           EVP_DigestVerify(ctx.get(), sig.data(), sig.size(),
                            reinterpret_cast<const unsigned char*>(transcript.data()),
                            transcript.size()) == 1;
  }

  static std::string HexPublic(const unsigned char* bytes, size_t size) {
    return Hex(bytes, size);
  }

 private:
  using Key = std::unique_ptr<EVP_PKEY, decltype(&EVP_PKEY_free)>;
  struct Secret {
    std::array<unsigned char, 32> value{};
    ~Secret() { OPENSSL_cleanse(value.data(), value.size()); }
  };
  static void Require(bool ok) {
    if (!ok) throw std::runtime_error("Device signing identity unavailable");
  }
  static int Digit(char c) { return c <= '9' ? c - '0' : c - 'a' + 10; }
  static bool IsHex(std::string_view value, size_t bytes) {
    return value.size() == bytes * 2 && std::all_of(value.begin(), value.end(),
        [](char c) { return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'); });
  }
  static std::string Hex(const unsigned char* bytes, size_t size) {
    constexpr char digits[] = "0123456789abcdef";
    std::string result;
    result.reserve(size * 2);
    for (size_t i = 0; i < size; ++i) {
      result += digits[bytes[i] >> 4]; result += digits[bytes[i] & 15];
    }
    return result;
  }
  static bool Label(const std::string& value) {
    return value.size() <= 128 && std::none_of(value.begin(), value.end(),
        [](unsigned char c) { return c < 32 || c == 127; });
  }
  Key key_{nullptr, EVP_PKEY_free};
  std::string public_key_, fingerprint_;
};
DeviceTrustIdentity::DeviceTrustIdentity(std::string_view seed) : impl_(std::make_unique<Impl>(seed)) {}
DeviceTrustIdentity::~DeviceTrustIdentity() = default;
std::string DeviceTrustIdentity::GeneratePrivateKey() { return Impl::GeneratePrivateKey(); }
std::string DeviceTrustIdentity::PairingInfo(const std::string& id, const std::string& name) const {
  return impl_->PairingInfo(id, name);
}
const std::string& DeviceTrustIdentity::Fingerprint() const { return impl_->Fingerprint(); }
std::optional<std::string> DeviceTrustIdentity::ChallengeResponse(std::string_view data,
    const std::string& id, const std::string& name, bool windows_unlock) const noexcept {
  return impl_->ChallengeResponse(data, id, name, windows_unlock);
}
std::string DeviceTrustIdentity::Advertise(std::string_view host_information,
                                           bool probe_windows_unlock) {
  auto info = nlohmann::json::parse(host_information.begin(), host_information.end());
  info["device_trust_version"] = 1;
  if (probe_windows_unlock) info["windows_unlock_probe"] = true;
  return info.dump();
}
std::optional<DeviceTrustIdentity::WindowsUnlockOffer>
DeviceTrustIdentity::VerifyWindowsUnlockOffer(std::string_view data,
    const std::string& expected_route, const std::string& expected_nonce) noexcept {
  if (data.empty() || data.size() > 4096 || expected_route.empty()) return std::nullopt;
  try {
    const auto msg = nlohmann::json::parse(data.begin(), data.end(), nullptr, false);
    if (!msg.is_object() || msg.value("type", "") != "device_trust_windows_unlock" ||
        msg.value("op", "") != "offer") {
      return std::nullopt;
    }
    WindowsUnlockOffer offer{
        msg.at("nonce").get<std::string>(),
        msg.at("host").get<std::string>(),
        msg.at("recipient").get<std::string>(),
        msg.at("account").get<std::string>(),
        expected_route};
    const auto signature = msg.at("signature").get<std::string>();
    if (!expected_nonce.empty() && offer.nonce != expected_nonce) return std::nullopt;
    if (offer.account.size() > 184 || offer.account.rfind("S-1-", 0) != 0) return std::nullopt;
    std::vector<unsigned char> tmp;
    if (!Impl::DecodeHex(offer.nonce, 32, tmp) || !Impl::DecodeHex(offer.recipient, 32, tmp)) {
      return std::nullopt;
    }
    const auto transcript = nlohmann::json::array({
        "crossdesk.windows-unlock.v2", offer.nonce, offer.host_key,
        offer.recipient, offer.account, offer.route}).dump();
    if (!Impl::VerifyEd25519(offer.host_key, transcript, signature)) return std::nullopt;
    return offer;
  } catch (const std::exception&) {
    return std::nullopt;
  }
}
std::optional<std::string> DeviceTrustIdentity::SealWindowsUnlockSubmit(
    const WindowsUnlockOffer& offer, std::string_view password) noexcept {
  if (password.empty() || password.size() > 1024 || password.find('\0') != std::string_view::npos) {
    return std::nullopt;
  }
  try {
    std::vector<unsigned char> pub;
    if (!Impl::DecodeHex(offer.recipient, 32, pub)) return std::nullopt;
    const auto info = nlohmann::json::array({
        "crossdesk.windows-unlock.v2", offer.nonce, offer.host_key,
        offer.recipient, offer.account, offer.route}).dump();
    constexpr OSSL_HPKE_SUITE suite{OSSL_HPKE_KEM_ID_X25519,
                                    OSSL_HPKE_KDF_ID_HKDF_SHA256,
                                    OSSL_HPKE_AEAD_ID_AES_GCM_128};
    std::unique_ptr<OSSL_HPKE_CTX, decltype(&OSSL_HPKE_CTX_free)> ctx(
        OSSL_HPKE_CTX_new(OSSL_HPKE_MODE_BASE, suite, OSSL_HPKE_ROLE_SENDER, nullptr, nullptr),
        OSSL_HPKE_CTX_free);
    if (!ctx) return std::nullopt;
    std::array<unsigned char, 32> enc{};
    size_t enc_len = enc.size();
    size_t ct_len = OSSL_HPKE_get_ciphertext_size(suite, password.size());
    std::vector<unsigned char> ciphertext(ct_len);
    if (OSSL_HPKE_encap(ctx.get(), enc.data(), &enc_len, pub.data(), pub.size(),
                        reinterpret_cast<const unsigned char*>(info.data()), info.size()) != 1 ||
        OSSL_HPKE_seal(ctx.get(), ciphertext.data(), &ct_len, nullptr, 0,
                       reinterpret_cast<const unsigned char*>(password.data()),
                       password.size()) != 1) {
      return std::nullopt;
    }
    return nlohmann::json{
        {"type", "device_trust_windows_unlock"},
        {"op", "submit"},
        {"nonce", offer.nonce},
        {"enc", Impl::HexPublic(enc.data(), enc_len)},
        {"ciphertext", Impl::HexPublic(ciphertext.data(), ct_len)}}.dump();
  } catch (const std::exception&) {
    return std::nullopt;
  }
}
std::optional<std::string> DeviceTrustIdentity::VerifyWindowsUnlockResult(
    std::string_view data, const WindowsUnlockOffer& offer) noexcept {
  if (data.empty() || data.size() > 4096) return std::nullopt;
  try {
    const auto msg = nlohmann::json::parse(data.begin(), data.end(), nullptr, false);
    if (!msg.is_object() || msg.value("type", "") != "device_trust_windows_unlock" ||
        msg.value("op", "") != "result" || msg.value("nonce", "") != offer.nonce) {
      return std::nullopt;
    }
    const auto status = msg.at("status").get<std::string>();
    if (status != "accepted" && status != "rejected" && status != "expired") return std::nullopt;
    const auto signature = msg.at("signature").get<std::string>();
    const auto transcript = nlohmann::json::array({
        "crossdesk.windows-unlock.result.v2", offer.nonce, status}).dump();
    if (!Impl::VerifyEd25519(offer.host_key, transcript, signature)) return std::nullopt;
    return status;
  } catch (const std::exception&) {
    return std::nullopt;
  }
}
void DeviceTrustIdentity::ClearSecret(std::string& value) {
  OPENSSL_cleanse(value.data(), value.size());
  value.clear();
}
bool DeviceTrustIdentity::IsChallenge(std::string_view data) noexcept {
  if (data.empty() || data.size() > 2048) return false;
  try {
    const auto message = nlohmann::json::parse(data.begin(), data.end(), nullptr, false);
    return message.is_object() && message.contains("type") && message["type"] == "device_trust_challenge";
  } catch (const std::exception&) { return false; }
}
}  // namespace crossdesk::mobile_controller
