package cn.crossdesk.mobile;

import org.json.JSONObject;
import org.junit.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public class WindowsUnlockAndTrafficTest {

    @Test
    public void unlockStoreIsolatesByServerDeviceHostKeyAndAccount() {
        Map<String, String> backing = new HashMap<>();
        WindowsUnlockStore store = new WindowsUnlockStore(new WindowsUnlockStore.Store() {
            @Override public String get(String key) { return backing.getOrDefault(key, ""); }
            @Override public void put(String key, String value) { backing.put(key, value); }
            @Override public void remove(String key) { backing.remove(key); }
            @Override public List<String> keysWithPrefix(String prefix) {
                List<String> keys = new ArrayList<>();
                for (String k : backing.keySet()) if (k.startsWith(prefix)) keys.add(k);
                return keys;
            }
        });

        assertTrue(store.save("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1000", "secret!"));
        assertEquals("secret!", store.load("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1000"));
        assertEquals("", store.load("api.crossdesk.cn:9099", "123456789", "hostkey2", "S-1-5-21-1000"));
        assertEquals("", store.load("other.example.com:9099", "123456789", "hostkey1", "S-1-5-21-1000"));
        assertTrue(store.hasAnySaved("api.crossdesk.cn:9099", "123456789"));

        store.forget("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1000");
        assertEquals("", store.load("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1000"));
        assertFalse(store.hasAnySaved("api.crossdesk.cn:9099", "123456789"));

        // Preset password saved before knowing hostKey or Windows SID promotes on offer accept and cleans fallback.
        assertTrue(store.savePreset("api.crossdesk.cn:9099", "123456789", "", "preset-pw"));
        WindowsUnlockStore.OfferMatch match = store.resolveForOffer("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1001");
        assertEquals("preset-pw", match.password);
        assertTrue(match.promotedFromPreset);
        store.promote("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1001", match.password);
        assertEquals("preset-pw", store.load("api.crossdesk.cn:9099", "123456789", "hostkey1", "S-1-5-21-1001"));
        assertEquals("", store.load("api.crossdesk.cn:9099", "123456789", WindowsUnlockStore.FALLBACK_HOST, WindowsUnlockStore.DEFAULT_ACCOUNT));

        store.forgetAll("api.crossdesk.cn:9099", "123456789");
        assertFalse(store.hasAnySaved("api.crossdesk.cn:9099", "123456789"));
    }

    @Test
    public void lockScreenStagesAndRelativeWheelBackendRouteCleanly() {
        RemotePrivacyScreen privacy = new RemotePrivacyScreen();
        privacy.setInteractiveStage("lock-screen");
        assertTrue(privacy.isLockedStage());
        privacy.setInteractiveStage("credential-ui");
        assertTrue(privacy.isLockedStage());
        privacy.setInteractiveStage("user-desktop");
        assertFalse(privacy.isLockedStage());

        List<int[]> absoluteCalls = new ArrayList<>();
        List<int[]> relativeCalls = new ArrayList<>();
        RemoteMouseInput input = new RemoteMouseInput(new RemoteMouseInput.Sender() {
            @Override public void send(float x, float y, int flag, int wheel) {
                absoluteCalls.add(new int[]{flag, wheel});
            }
            @Override public void sendRelativeWheel(int flag, int wheel, int wheelDelta) {
                relativeCalls.add(new int[]{flag, wheel, wheelDelta});
            }
        });
        input.wheelRelative(1, -1, 120, -120, RemoteMouseInput.WheelBackend.DEFAULT);
        input.wheelRelative(1, -1, 120, -120, RemoteMouseInput.WheelBackend.X11);
        input.wheelRelative(1, -1, 120, -120, RemoteMouseInput.WheelBackend.WAYLAND);

        assertTrue(absoluteCalls.isEmpty());
        assertEquals(6, relativeCalls.size());
        assertArrayEquals(new int[]{8, 1, 120}, relativeCalls.get(0));
        assertArrayEquals(new int[]{7, -1, -120}, relativeCalls.get(1));
        assertArrayEquals(new int[]{8, -1, -120}, relativeCalls.get(2));
        assertArrayEquals(new int[]{7, -1, -120}, relativeCalls.get(3));
        assertArrayEquals(new int[]{8, 1, 120}, relativeCalls.get(4));
        assertArrayEquals(new int[]{7, 1, 120}, relativeCalls.get(5));
    }

    @Test
    public void peripheralPreferencesExposeSafeDefaults() {
        assertTrue(PeripheralPreferences.captureHardwareMouse(null));
        assertEquals(PeripheralPreferences.UNLOCK_MODE_PIN, PeripheralPreferences.windowsUnlockMode(null));
        assertTrue(PeripheralPreferences.autoUnlockWindows(null));
        assertEquals(1.0f, PeripheralPreferences.wheelSensitivity(null), 0.001f);
        assertEquals(1.0f, PeripheralPreferences.pointerSensitivity(null), 0.001f);
        assertFalse(PeripheralPreferences.naturalScroll(null));
        assertTrue(PeripheralPreferences.directPhysicalKeyboard(null));
        assertTrue(PeripheralPreferences.sideSpecificModifiers(null));
        assertTrue(PeripheralPreferences.autoPopupKeyboard(null));
        assertFalse(PeripheralPreferences.autoMicrophone(null));
        assertFalse(PeripheralPreferences.accessibilityCapture(null));
        assertTrue(PeripheralPreferences.accessibilitySwitchRemap(null));
    }

    @Test
    public void sessionTrafficCounterAccumulatesAndFormatsBytes() throws Exception {
        RemoteNetworkStatistics stats = new RemoteNetworkStatistics();
        JSONObject r1 = new JSONObject("{\"mode\":0,\"srtp\":true,\"rtt\":15,"
                + "\"total\":{\"inbound\":8000000,\"outbound\":0,\"loss\":0}}");
        JSONObject r2 = new JSONObject("{\"mode\":0,\"srtp\":true,\"rtt\":18,"
                + "\"total\":{\"inbound\":8000000,\"outbound\":8000000,\"loss\":0}}");

        stats.receive(new RemoteNetworkStatistics.Report(r1), 10.0);
        assertEquals(0L, stats.snapshot(10.0).totalBytes);

        // 1 second elapsed at (8Mbps + 8Mbps) = 16 Mbps = 2,000,000 bytes/sec
        stats.receive(new RemoteNetworkStatistics.Report(r2), 11.0);
        assertEquals(2_000_000L, stats.snapshot(11.0).totalBytes);
        assertEquals("1.91 MB", RemoteNetworkStatistics.bytes(2_000_000L));
        assertEquals("512 B", RemoteNetworkStatistics.bytes(512L));
        assertEquals("1.5 KB", RemoteNetworkStatistics.bytes(1536L));
    }
}
