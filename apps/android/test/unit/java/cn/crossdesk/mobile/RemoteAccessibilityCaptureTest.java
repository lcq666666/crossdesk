package cn.crossdesk.mobile;

import android.view.KeyEvent;
import org.junit.Test;
import static org.junit.Assert.*;

public class RemoteAccessibilityCaptureTest {

    private static final int FLAG_SOFT_KEYBOARD = KeyEvent.FLAG_SOFT_KEYBOARD;
    private static final int FLAG_VIRTUAL_HARD_KEY = KeyEvent.FLAG_VIRTUAL_HARD_KEY;
    private static final int KEYCODE_ALL_APPS = 284;

    @Test
    public void hardwareSystemKeysNeverGetIntercepted() {
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_VOLUME_UP, 115, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_VOLUME_DOWN, 114, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_POWER, 116, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_BRIGHTNESS_UP, 225, 0,
                        true, false, false, true, true));
    }

    @Test
    public void externalKeyboardKeysAndSwitchKeysAreCapturedBeforeOs() {
        assertEquals(RemoteAccessibilityCapture.Decision.CAPTURE_KEY,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_ESCAPE, 1, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.CAPTURE_KEY,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_META_LEFT, 125, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.CAPTURE_KEY,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_BACK, 158, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.TASK_SWITCH,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_APP_SWITCH, 580, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.TASK_SWITCH,
                RemoteAccessibilityCapture.classify(KEYCODE_ALL_APPS, 0, 0,
                        true, false, false, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.CAPTURE_KEY,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_APP_SWITCH, 580, 0,
                        true, false, false, true, false));
    }

    @Test
    public void mouseRightButtonBackAndTouchNavAreSeparatedCleanly() {
        assertEquals(RemoteAccessibilityCapture.Decision.RIGHT_MOUSE_BUTTON,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_BACK, 0x111, 0,
                        true, true, false, false, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_BACK, 0, FLAG_VIRTUAL_HARD_KEY,
                        true, false, true, false, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_A, 0, FLAG_SOFT_KEYBOARD,
                        true, false, true, true, true));
        assertEquals(RemoteAccessibilityCapture.Decision.IGNORE,
                RemoteAccessibilityCapture.classify(KeyEvent.KEYCODE_BACK, 158, 0,
                        true, false, false, false, true));
    }
}
