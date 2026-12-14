package cn.crossdesk.mobile;

import android.os.Build;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/** Tracks Activity key dispatch independently of Android views, IME edits and screen shortcuts. */
final class RemotePhysicalKeyboard {
    interface Sender { void key(int code, boolean down); }

    private static final int TAB = 0x09, SHIFT = 0x10, CTRL = 0x11, ALT = 0x12, WIN = 0x5B, RWIN = 0x5C;
    private static final int LSHIFT = 0xA0, RSHIFT = 0xA1, LCTRL = 0xA2, RCTRL = 0xA3, LALT = 0xA4, RALT = 0xA5;
    private static final int SCAN_ESC = 1; // Linux input-event-codes.h: KEY_ESC
    private static final int SCAN_BACK = 158; // Linux KEY_BACK
    private final Sender sender;
    private final Consumer<String> commit;
    private final Map<Integer, Integer> accents = new HashMap<>();
    private final Map<Long, Press> presses = new HashMap<>();
    // Different keys/devices can own the same remote code. Keep first-down order for cleanup.
    private final Set<Integer> held = new LinkedHashSet<>();
    private boolean rightCtrlAsWin, altCapsAsAltTab, sideSpecificModifiers = true, directPassthrough = true, accessibilityExclusive;

    RemotePhysicalKeyboard(Sender sender) {
        this(sender, text -> {});
    }

    RemotePhysicalKeyboard(Sender sender, Consumer<String> commit) {
        this.sender = sender;
        this.commit = commit;
    }

    void setRightCtrlAsWin(boolean enabled) { rightCtrlAsWin = enabled; }
    void setAltCapsAsAltTab(boolean enabled) { altCapsAsAltTab = enabled; }
    void setSideSpecificModifiers(boolean enabled) { sideSpecificModifiers = enabled; }
    void setDirectPassthrough(boolean enabled) { directPassthrough = enabled; }
    void setAccessibilityExclusive(boolean enabled) { accessibilityExclusive = enabled; }
    boolean isDirectPassthrough() { return directPassthrough; }

    boolean hasShortcutModifier() {
        return held.contains(CTRL) || held.contains(LCTRL) || held.contains(RCTRL)
                || held.contains(ALT) || held.contains(LALT) || held.contains(RALT)
                || held.contains(WIN) || held.contains(RWIN);
    }
    boolean isHeld(int code) { return held.contains(code); }

    // Keep repeats and key-up local even if the shortcut's modifiers go up first.
    void consumeLocally(KeyEvent event) {
        up(event.getDeviceId(), event.getKeyCode());
        presses.put(identity(event.getDeviceId(), event.getKeyCode()), new Press(0, true, false));
    }

    boolean down(int device, int key, int repeatCount, boolean escBack, boolean hardware,
                 IntPredicate forwardNewPress) {
        long id = identity(device, key);
        if (repeatCount != 0) {
            Press existing = presses.get(id);
            if (existing == null) return false;
            if (existing.repeatable) sender.key(existing.code, true);
            return true;
        }
        up(device, key);
        boolean capsAsTab = hardware && altCapsAsAltTab && key == KeyEvent.KEYCODE_CAPS_LOCK
                && (isPhysicalAlt(device, KeyEvent.KEYCODE_ALT_LEFT) || isPhysicalAlt(device, KeyEvent.KEYCODE_ALT_RIGHT));
        int code = (hardware && sideSpecificModifiers)
                ? KeyMap.physicalWindowsCode(key)
                : KeyMap.windowsCode(key);
        if (capsAsTab) code = TAB;
        else if (hardware && rightCtrlAsWin && key == KeyEvent.KEYCODE_CTRL_RIGHT) code = WIN;
        else if (accessibilityExclusive && hardware && (key == KeyEvent.KEYCODE_HOME || key == KeyEvent.KEYCODE_SEARCH)) code = WIN;
        else if (escBack) code = 0x1B;
        if (code == 0 || !forwardNewPress.test(code)) return false;
        presses.put(id, new Press(code, hardware, !capsAsTab && !modifier(code)));
        if (held.add(code)) sender.key(code, true);
        return true;
    }

    boolean down(KeyEvent event, boolean hardware, IntPredicate forwardNewPress) {
        return down(event, hardware, false, false, forwardNewPress);
    }

    boolean down(KeyEvent event, boolean hardware, boolean layoutText, boolean windowsHost,
                 IntPredicate forwardNewPress) {
        int device = event.getDeviceId(), key = event.getKeyCode();
        long id = identity(device, key);
        if (!layoutText) accents.remove(device);
        if (event.getRepeatCount() != 0) {
            Press existing = presses.get(id);
            if (existing == null) return false;
            if (existing.code == 0) {
                if (layoutText) typeCharacter(event);
            } else if (existing.repeatable) sender.key(existing.code, true);
            return true;
        }
        // Android can deliver a new first down after dropping the previous up.
        up(device, key);

        boolean capsAsTab = hardware && altCapsAsAltTab && key == KeyEvent.KEYCODE_CAPS_LOCK
                && (isPhysicalAlt(device, KeyEvent.KEYCODE_ALT_LEFT) || isPhysicalAlt(device, KeyEvent.KEYCODE_ALT_RIGHT));
        int code = (hardware && sideSpecificModifiers)
                ? KeyMap.physicalWindowsCode(key)
                : KeyMap.windowsCode(key);
        if (capsAsTab) code = TAB;
        else if (hardware && rightCtrlAsWin && key == KeyEvent.KEYCODE_CTRL_RIGHT) code = WIN;
        else if (isEscBack(event) || (accessibilityExclusive && hardware && isCapturedPhysicalBackAsEsc(event))) code = 0x1B;
        else if (accessibilityExclusive && hardware && (key == KeyEvent.KEYCODE_HOME || key == KeyEvent.KEYCODE_SEARCH)) code = WIN;
        if (!forwardNewPress.test(code)) {
            accents.remove(device);
            return false;
        }
        if (hardware && layoutText && !capsAsTab) {
            int typingKey = windowsHost ? windowsTypingKey(event, code) : 0;
            if (typingKey != 0) {
                code = typingKey;
            } else if (typeCharacter(event)) {
                presses.put(id, new Press(0, true, false)); // No remote key-up for a text commit.
                return true;
            }
        }
        if (!modifier(code) && key != KeyEvent.KEYCODE_CAPS_LOCK) accents.remove(device);
        if (code == 0) return false;

        // Alt is already held remotely. Replace only Caps, and cycle once per press even if
        // Android repeats Caps (including after Alt goes up before Caps).
        presses.put(id, new Press(code, hardware, !capsAsTab && !modifier(code)));
        if (held.add(code)) sender.key(code, true);
        return true;
    }

    // Right Alt can select a character or act as an ordinary shortcut. Only
    // treat it as AltGr when the device's own character map changes the result.
    boolean layoutChord(KeyEvent event) {
        if (event.isCtrlPressed() || event.isMetaPressed() || isHeld(CTRL) || isHeld(WIN)) return false;
        if (!event.isAltPressed() && !isHeld(ALT)) return true;
        int meta = event.getMetaState();
        int alt = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON | KeyEvent.META_ALT_RIGHT_ON;
        return (meta & KeyEvent.META_ALT_RIGHT_ON) != 0 && (meta & KeyEvent.META_ALT_LEFT_ON) == 0
                && event.getUnicodeChar() != 0 && event.getUnicodeChar() != event.getUnicodeChar(meta & ~alt);
    }

    // Windows IMEs need key edges for composition and candidate selection.
    // Keep dead-key sequences and AltGr characters on the layout-text path.
    private int windowsTypingKey(KeyEvent event, int code) {
        if (accents.containsKey(event.getDeviceId()) || hasShortcutModifier() ||
                event.isAltPressed() || event.isCtrlPressed() || event.isMetaPressed()) return 0;
        int ch = event.getUnicodeChar();
        if (ch >= 'a' && ch <= 'z') return ch - 'a' + 'A';
        if (ch >= 'A' && ch <= 'Z') return ch;
        if (ch < ' ' || ch > '~') return 0;
        // OEM and number-row keys can produce other symbols on a local layout.
        return KeyMap.ascii((char) ch) == (code | (event.isShiftPressed() ? 0x100 : 0)) ? code : 0;
    }

    private boolean typeCharacter(KeyEvent event) {
        int key = event.getKeyCode();
        if (key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN
                || !layoutChord(event)) return false;
        int value = event.getUnicodeChar();
        int device = event.getDeviceId();
        boolean dead = (value & KeyCharacterMap.COMBINING_ACCENT) != 0;
        int cp = value & KeyCharacterMap.COMBINING_ACCENT_MASK;
        if (!Character.isValidCodePoint(cp) || Character.isISOControl(cp)
                || cp == ' ' && !accents.containsKey(device)) return false;
        Integer accent = accents.remove(device);
        if (accent != null) {
            int composed = KeyEvent.getDeadChar(accent, cp);
            if (composed != 0) { commit.accept(new String(Character.toChars(composed))); return true; }
            commit.accept(new String(Character.toChars(accent)));
        }
        if (dead) accents.put(device, cp);
        else commit.accept(new String(Character.toChars(cp)));
        return true;
    }

    boolean up(int device, int key) {
        Press press = presses.remove(identity(device, key));
        if (press == null) return false;
        if (press.code != 0) releaseIfUnowned(press.code);
        return true;
    }

    void releaseDevice(int device) {
        accents.remove(device);
        presses.keySet().removeIf(id -> (int) (id >> 32) == device);
        releaseUnowned();
    }

    void resetTextContext() { accents.clear(); }

    void releaseAll() {
        resetTextContext();
        presses.clear();
        releaseUnowned();
    }

    private void releaseUnowned() {
        List<Integer> codes = new ArrayList<>(held);
        for (int i = codes.size() - 1; i >= 0; i--) releaseIfUnowned(codes.get(i));
    }

    private void releaseIfUnowned(int code) {
        for (Press press : presses.values()) if (press.code == code) return;
        if (held.remove(code)) sender.key(code, false);
    }

    private boolean isPhysicalAlt(int device, int key) {
        Press press = presses.get(identity(device, key));
        return press != null && press.hardware && (press.code == ALT || press.code == LALT || press.code == RALT);
    }

    static boolean isEscBack(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_BACK || !event.isFromSource(InputDevice.SOURCE_KEYBOARD)
                || (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) != 0) return false;
        // A compatibility layer can preserve KEY_ESC even if it loses the device ID.
        if (event.getScanCode() == SCAN_ESC) return true;
        // The Honor GT2 Pro smart keyboard reports Esc as Linux KEY_BACK on this tablet.
        if (event.getScanCode() != SCAN_BACK || !"CHG-W60".equals(Build.MODEL)
                || (event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) return false;
        InputDevice device = event.getDevice();
        return device != null && !device.isVirtual()
                && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    static boolean isCapturedPhysicalBackAsEsc(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_BACK || !event.isFromSource(InputDevice.SOURCE_KEYBOARD)
                || (event.getFlags() & (KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_VIRTUAL_HARD_KEY)) != 0) {
            return false;
        }
        if (event.getScanCode() == SCAN_ESC) return true;
        InputDevice device = event.getDevice();
        return device != null && !device.isVirtual()
                && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    private static boolean modifier(int code) {
        return code == SHIFT || code == CTRL || code == ALT || code == WIN || code == RWIN
                || (code >= LSHIFT && code <= RALT);
    }

    private static long identity(int device, int key) { return ((long) device << 32) | (key & 0xffffffffL); }

    private static final class Press {
        final int code;
        final boolean hardware, repeatable;
        Press(int code, boolean hardware, boolean repeatable) {
            this.code = code;
            this.hardware = hardware;
            this.repeatable = repeatable;
        }
    }
}
