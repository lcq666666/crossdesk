package cn.crossdesk.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import java.util.HashSet;
import java.util.Set;

/** Coordinates system Accessibility key filtering during active interactive remote sessions. */
final class RemoteAccessibilityCapture {
    private static final int KEYCODE_ALL_APPS = 284; // Added in Android 9 (API 28).
    private static final int SCAN_ESC = 1;
    private static final int SCAN_RIGHT_BUTTON_BACK = 0x111;

    enum Decision {
        IGNORE,
        CAPTURE_KEY,
        RIGHT_MOUSE_BUTTON,
        TASK_SWITCH
    }

    interface Host {
        boolean isCaptureArmed();
        boolean dispatchCapturedKey(KeyEvent event);
        boolean handleRightMouseButton(KeyEvent event);
        boolean triggerRemoteTaskSwitch();
        boolean switchRemapEnabled();
        void releaseCapturedKeys();
        default void onServiceStateChanged(boolean connected) { }
    }

    static final RemoteAccessibilityCapture INSTANCE = new RemoteAccessibilityCapture();

    private Host host;
    private volatile boolean serviceConnected;
    private final Set<Long> syntheticSwitchKeys = new HashSet<>();

    RemoteAccessibilityCapture() { }

    void register(Host nextHost) {
        host = nextHost;
        if (nextHost != null) nextHost.onServiceStateChanged(serviceConnected);
    }

    void unregister(Host targetHost) {
        if (host != targetHost) return;
        syntheticSwitchKeys.clear();
        host = null;
    }

    void setServiceConnected(boolean connected) {
        if (serviceConnected == connected) return;
        serviceConnected = connected;
        syntheticSwitchKeys.clear();
        Host current = host;
        if (current != null) {
            if (!connected) current.releaseCapturedKeys();
            current.onServiceStateChanged(connected);
        }
    }

    boolean isServiceConnected() {
        return serviceConnected;
    }

    void resetTracking() {
        syntheticSwitchKeys.clear();
    }

    static boolean isServiceEnabled(Context context) {
        if (INSTANCE.serviceConnected) return true;
        if (context == null) return false;
        String enabled = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null || enabled.isEmpty()) return false;
        ComponentName expected = new ComponentName(context, CrossDeskAccessibilityService.class);
        for (String item : enabled.split(":")) {
            ComponentName parsed = ComponentName.unflattenFromString(item.trim());
            if (expected.equals(parsed)) return true;
        }
        return false;
    }

    static boolean isKeyboardFocusCompatible(View focus) {
        return !(focus instanceof EditText) || (focus instanceof RemoteKeyboardInput);
    }

    static boolean isHardwareSystemControlKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP:
            case KeyEvent.KEYCODE_CAMERA:
            case KeyEvent.KEYCODE_BRIGHTNESS_DOWN:
            case KeyEvent.KEYCODE_BRIGHTNESS_UP:
            case KeyEvent.KEYCODE_MUTE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                return true;
            default:
                return false;
        }
    }

    static Decision classify(int keyCode, int scanCode, int flags, boolean fromKeyboard,
                             boolean fromMouse, boolean virtualDevice, boolean alphabeticKeyboard,
                             boolean switchRemapEnabled) {
        if (isHardwareSystemControlKey(keyCode)) return Decision.IGNORE;
        if (keyCode == KeyEvent.KEYCODE_BACK && scanCode == SCAN_RIGHT_BUTTON_BACK) {
            return Decision.RIGHT_MOUSE_BUTTON;
        }
        if ((flags & (KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_VIRTUAL_HARD_KEY)) != 0
                && scanCode != SCAN_ESC) {
            return Decision.IGNORE;
        }
        if (fromMouse && !fromKeyboard) return Decision.IGNORE;
        if (!fromKeyboard || virtualDevice) return Decision.IGNORE;
        if (keyCode == KeyEvent.KEYCODE_BACK && scanCode != SCAN_ESC && !alphabeticKeyboard) {
            return Decision.IGNORE;
        }
        if (switchRemapEnabled && (keyCode == KeyEvent.KEYCODE_APP_SWITCH || keyCode == KEYCODE_ALL_APPS)) {
            return Decision.TASK_SWITCH;
        }
        return Decision.CAPTURE_KEY;
    }

    boolean onKeyEvent(KeyEvent event) {
        if (event == null || Looper.myLooper() != Looper.getMainLooper()) return false;
        Host current = host;
        if (current == null || !serviceConnected || !current.isCaptureArmed()) {
            syntheticSwitchKeys.clear();
            return false;
        }
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        int keyCode = event.getKeyCode();
        long identity = ((long) event.getDeviceId() << 32) | (keyCode & 0xffffffffL);
        if (action == KeyEvent.ACTION_UP && syntheticSwitchKeys.remove(identity)) {
            return true;
        }
        InputDevice device = event.getDevice();
        boolean virtualDevice = device == null || device.isVirtual();
        boolean alphabetic = device != null && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
        Decision decision = classify(
                keyCode,
                event.getScanCode(),
                event.getFlags(),
                event.isFromSource(InputDevice.SOURCE_KEYBOARD),
                event.isFromSource(InputDevice.SOURCE_MOUSE),
                virtualDevice,
                alphabetic,
                current.switchRemapEnabled());
        switch (decision) {
            case RIGHT_MOUSE_BUTTON:
                return current.handleRightMouseButton(event);
            case TASK_SWITCH:
                if (action == KeyEvent.ACTION_DOWN) {
                    syntheticSwitchKeys.add(identity);
                    if (event.getRepeatCount() == 0) current.triggerRemoteTaskSwitch();
                }
                return true;
            case CAPTURE_KEY:
                return current.dispatchCapturedKey(event);
            case IGNORE:
            default:
                return false;
        }
    }

    static void openAccessibilitySettings(Activity activity, Runnable onLaunched) {
        if (activity == null || activity.isFinishing()) return;
        String hint = L10n.tr("请在系统「无障碍」设置中找到并开启「CrossDesk 无障碍键鼠独占」。开启后仅在全屏远控时接管外接键盘 Esc、Win、Ctrl+Win、Alt+Tab 与切换键，防止平板系统抢占；触屏底部系统手势仍由系统保留。");
        if (Build.VERSION.SDK_INT >= 33) {
            hint += "\n\n" + L10n.tr("若系统提示「受限设置」，请先打开 CrossDesk「应用信息」右上角菜单 →「允许受限设置」，再返回开启无障碍。");
        }
        new AlertDialog.Builder(activity)
                .setTitle(L10n.tr("开启全屏无障碍键鼠独占"))
                .setMessage(hint)
                .setNegativeButton(L10n.tr("取消"), null)
                .setPositiveButton(L10n.tr("前往系统无障碍"), (d, w) -> {
                    Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        activity.startActivity(intent);
                        if (onLaunched != null) onLaunched.run();
                    } catch (RuntimeException ignored) {
                    }
                })
                .show();
    }
}
