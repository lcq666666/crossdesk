package cn.crossdesk.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class AutoKeyboardTriggerTest {

    @Test
    public void opensSoftKeyboardAfterSettleDelayWhenStayingOnTextCursor() {
        AutoKeyboardTrigger trigger = new AutoKeyboardTrigger();
        trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 100L, false, false, false);
        long delay = trigger.scheduleRemoteTap(110L, false, false, false);
        assertEquals(AutoKeyboardTrigger.SETTLE_DELAY_MS, delay);
        // Must not open immediately before settle (allows drag-select, double-tap, or host cursor update)
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onSettleTimeout(200L, false, false, false));
        assertEquals(AutoKeyboardTrigger.Action.OPEN_SOFT_KEYBOARD,
                trigger.onSettleTimeout(110L + delay, false, false, false));
        // Debounce prevents immediate re-trigger right after
        long nextDelay = trigger.scheduleRemoteTap(400L, false, false, false);
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onSettleTimeout(400L + nextDelay, false, false, false));
    }

    @Test
    public void opensSoftKeyboardWhenTextShapeArrivesShortlyAfterTouchTap() {
        AutoKeyboardTrigger trigger = new AutoKeyboardTrigger();
        long delay = trigger.scheduleRemoteTap(1000L, false, false, false);
        assertTrue(delay > 0L);
        // Host switches cursor to text quickly at +80ms -> waits until settle finishes
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 1080L, false, false, false));
        assertEquals(AutoKeyboardTrigger.Action.OPEN_SOFT_KEYBOARD,
                trigger.onSettleTimeout(1000L + delay, false, false, false));

        // Late transition after settle delay still triggers within TAP_SHAPE_WINDOW_MS
        AutoKeyboardTrigger late = new AutoKeyboardTrigger();
        late.scheduleRemoteTap(2000L, false, false, false);
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                late.onSettleTimeout(2000L + AutoKeyboardTrigger.SETTLE_DELAY_MS, false, false, false));
        assertEquals(AutoKeyboardTrigger.Action.OPEN_SOFT_KEYBOARD,
                late.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT,
                        2000L + AutoKeyboardTrigger.SETTLE_DELAY_MS + 100L, false, false, false));
    }

    @Test
    public void cancelsWhenStaleTextCursorMovesToNonTextTargetOrUserDragsOrDoubleTaps() {
        AutoKeyboardTrigger trigger = new AutoKeyboardTrigger();
        trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 100L, false, false, false);
        long delay = trigger.scheduleRemoteTap(110L, false, false, false);
        // Moving cursor to arrow/embedded cancels pending check
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onHostCursorShapeChanged(0, 160L, false, false, false));
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onSettleTimeout(110L + delay, false, false, false));

        // Drag or double-tap cancels pending check
        trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 500L, false, false, false);
        trigger.scheduleRemoteTap(600L, false, false, false);
        trigger.onNonTapInteraction();
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onSettleTimeout(600L + AutoKeyboardTrigger.SETTLE_DELAY_MS, false, false, false));
    }

    @Test
    public void respectsCooldownAfterManualKeyboardClose() {
        AutoKeyboardTrigger trigger = new AutoKeyboardTrigger();
        trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 100L, false, false, false);
        trigger.setKeyboardOpen(true, 100L);
        trigger.setKeyboardOpen(false, 1000L);
        assertEquals(-1L, trigger.scheduleRemoteTap(1500L, false, false, false));
        long ok = trigger.scheduleRemoteTap(3200L, false, false, false);
        assertTrue(ok > 0L);
        assertEquals(AutoKeyboardTrigger.Action.OPEN_SOFT_KEYBOARD,
                trigger.onSettleTimeout(3200L + ok, false, false, false));
    }

    @Test
    public void hoverAndSuppressedModesDoNotTrigger() {
        AutoKeyboardTrigger trigger = new AutoKeyboardTrigger();
        assertEquals(AutoKeyboardTrigger.Action.NONE,
                trigger.onHostCursorShapeChanged(AutoKeyboardTrigger.CURSOR_SHAPE_TEXT, 1000L, false, false, false));
        trigger.setHardwareKeyboardAttached(true);
        long hwDelay = trigger.scheduleRemoteTap(1200L, false, false, false);
        assertEquals(AutoKeyboardTrigger.Action.ACTIVATE_PHYSICAL_INPUT,
                trigger.onSettleTimeout(1200L + hwDelay, false, false, false));

        assertEquals(-1L, trigger.scheduleRemoteTap(2000L, true, false, false));
        assertEquals(-1L, trigger.scheduleRemoteTap(2000L, false, true, false));
        assertEquals(-1L, trigger.scheduleRemoteTap(2000L, false, false, true));
        trigger.setEnabled(false);
        assertEquals(-1L, trigger.scheduleRemoteTap(2000L, false, false, false));
    }
}
