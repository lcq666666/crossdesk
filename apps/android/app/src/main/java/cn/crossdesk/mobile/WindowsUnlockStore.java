package cn.crossdesk.mobile;

/**
 * Keystore-backed credential store for Windows lock screen auto-unlock (HPKE).
 * Scoped by signaling server, remote target, host Ed25519 key, and Windows account SID.
 */
final class WindowsUnlockStore {
    static final String DEFAULT_ACCOUNT = "_default";
    static final String FALLBACK_HOST = "_";

    interface Store {
        String get(String key) throws Exception;
        void put(String key, String value) throws Exception;
        void remove(String key);
        default java.util.List<String> keysWithPrefix(String prefix) { return java.util.Collections.emptyList(); }
    }

    static final class OfferMatch {
        final String password;
        final boolean promotedFromPreset;

        OfferMatch(String password, boolean promotedFromPreset) {
            this.password = password;
            this.promotedFromPreset = promotedFromPreset;
        }
    }

    private final Store store;

    WindowsUnlockStore(SecretStore secrets) {
        this(new Store() {
            @Override public String get(String key) throws Exception { return secrets.get(key); }
            @Override public void put(String key, String value) throws Exception { secrets.put(key, value); }
            @Override public void remove(String key) { secrets.remove(key); }
            @Override public java.util.List<String> keysWithPrefix(String prefix) { return secrets.keysWithPrefix(prefix); }
        });
    }

    WindowsUnlockStore(Store store) {
        this.store = store;
    }

    static String remotePrefix(String serverKey, String remoteId) {
        return "win_unlock|" + safe(serverKey) + "|" + safe(remoteId) + "|";
    }

    static String scopeKey(String serverKey, String remoteId, String hostKey, String account) {
        return remotePrefix(serverKey, remoteId) + safe(hostKey) + "|" + safe(account);
    }

    String load(String serverKey, String remoteId, String hostKey, String account) {
        if (empty(hostKey) || empty(account)) return "";
        try {
            String value = store.get(scopeKey(serverKey, remoteId, hostKey, account));
            return value == null ? "" : value;
        } catch (Exception ignored) {
            return "";
        }
    }

    OfferMatch resolveForOffer(String serverKey, String remoteId, String hostKey, String account) {
        String exact = load(serverKey, remoteId, hostKey, account);
        if (!exact.isEmpty()) return new OfferMatch(exact, false);
        String hostPreset = load(serverKey, remoteId, hostKey, DEFAULT_ACCOUNT);
        if (!hostPreset.isEmpty()) return new OfferMatch(hostPreset, true);
        String remotePreset = load(serverKey, remoteId, FALLBACK_HOST, DEFAULT_ACCOUNT);
        if (!remotePreset.isEmpty()) return new OfferMatch(remotePreset, true);
        return new OfferMatch("", false);
    }

    boolean save(String serverKey, String remoteId, String hostKey, String account, String password) {
        if (empty(hostKey) || empty(account) || empty(password)) return false;
        try {
            store.put(scopeKey(serverKey, remoteId, hostKey, account), password);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    boolean savePreset(String serverKey, String remoteId, String hostKey, String password) {
        if (empty(remoteId) || empty(password)) return false;
        String hostScope = empty(hostKey) ? FALLBACK_HOST : hostKey;
        return save(serverKey, remoteId, hostScope, DEFAULT_ACCOUNT, password);
    }

    void promote(String serverKey, String remoteId, String hostKey, String account, String password) {
        if (save(serverKey, remoteId, hostKey, account, password)) {
            forget(serverKey, remoteId, hostKey, DEFAULT_ACCOUNT);
            forget(serverKey, remoteId, FALLBACK_HOST, DEFAULT_ACCOUNT);
        }
    }

    boolean hasAnySaved(String serverKey, String remoteId) {
        if (empty(remoteId)) return false;
        return !store.keysWithPrefix(remotePrefix(serverKey, remoteId)).isEmpty();
    }

    void forget(String serverKey, String remoteId, String hostKey, String account) {
        if (empty(hostKey) || empty(account)) return;
        store.remove(scopeKey(serverKey, remoteId, hostKey, account));
    }

    void forgetOffer(String serverKey, String remoteId, String hostKey, String account) {
        forget(serverKey, remoteId, hostKey, account);
        forget(serverKey, remoteId, hostKey, DEFAULT_ACCOUNT);
        forget(serverKey, remoteId, FALLBACK_HOST, DEFAULT_ACCOUNT);
    }

    void forgetAll(String serverKey, String remoteId) {
        if (empty(remoteId)) return;
        for (String key : store.keysWithPrefix(remotePrefix(serverKey, remoteId))) {
            store.remove(key);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace("|", "_");
    }

    private static boolean empty(String value) {
        return value == null || value.isEmpty();
    }
}
