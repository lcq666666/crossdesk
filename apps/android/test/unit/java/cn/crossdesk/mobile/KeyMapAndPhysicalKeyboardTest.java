package cn.crossdesk.mobile;

import android.view.KeyEvent;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class KeyMapAndPhysicalKeyboardTest {

    @Test
    public void physicalWindowsCodeSeparatesLeftAndRightModifiersAndMapsExtraKeys() {
        assertEquals(0x11, KeyMap.windowsCode(KeyEvent.KEYCODE_CTRL_LEFT));
        assertEquals(0xA0, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertEquals(0xA1, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_SHIFT_RIGHT));
        assertEquals(0xA2, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_CTRL_LEFT));
        assertEquals(0xA3, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_CTRL_RIGHT));
        assertEquals(0xA4, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_ALT_LEFT));
        assertEquals(0xA5, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_ALT_RIGHT));
        assertEquals(0x5B, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_META_LEFT));
        assertEquals(0x5C, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_META_RIGHT));
        assertEquals(0x5D, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_MENU));
        assertEquals(0xB3, KeyMap.physicalWindowsCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
    }

    @Test
    public void physicalKeyboardTracksSideModifiersShortcutsAndAltCaps() {
        List<int[]> sent = new ArrayList<>();
        RemotePhysicalKeyboard kb = new RemotePhysicalKeyboard((code, down) -> sent.add(new int[]{code, down ? 1 : 0}));
        kb.setAltCapsAsAltTab(true);
        kb.setRightCtrlAsWin(true);

        assertTrue(kb.down(7, KeyEvent.KEYCODE_CTRL_LEFT, 0, false, true, c -> true));
        assertTrue(kb.hasShortcutModifier());
        assertTrue(kb.isHeld(0xA2));

        assertTrue(kb.down(7, KeyEvent.KEYCODE_CTRL_RIGHT, 0, false, true, c -> true));
        assertTrue(kb.isHeld(0x5B));

        assertTrue(kb.down(7, KeyEvent.KEYCODE_ALT_RIGHT, 0, false, true, c -> true));
        assertTrue(kb.down(7, KeyEvent.KEYCODE_CAPS_LOCK, 0, false, true, c -> true));
        assertTrue(kb.isHeld(0x09)); // Tab from Alt+Caps

        kb.releaseAll();
        assertFalse(kb.hasShortcutModifier());
        assertFalse(kb.isHeld(0xA2));
        assertFalse(kb.isHeld(0x5B));
        assertFalse(kb.isHeld(0xA5));
        assertFalse(kb.isHeld(0x09));

        // Exclusive Accessibility mode maps physical HOME/SEARCH to Win and tracks Ctrl+Win cleanly.
        kb.setAccessibilityExclusive(true);
        assertTrue(kb.down(8, KeyEvent.KEYCODE_CTRL_LEFT, 0, false, true, c -> true));
        assertTrue(kb.down(8, KeyEvent.KEYCODE_HOME, 0, false, true, c -> true));
        assertTrue(kb.isHeld(0xA2));
        assertTrue(kb.isHeld(0x5B));
        kb.releaseAll();
        assertFalse(kb.isHeld(0xA2));
        assertFalse(kb.isHeld(0x5B));
    }
}
