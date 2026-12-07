package cn.crossdesk.mobile;

/**
 * Decides when a completed single-finger tap on a remote text field (I-beam cursor) should
 * automatically open the soft keyboard or activate direct physical-keyboard typing, without
 * interfering with drag-to-select, double-tap copy, hardware mouse input, or recent dismissals.
 */
final class AutoKeyboardTrigger {
    static final int CURSOR_SHAPE_TEXT = 7; // RemoteCursorShape::text
    static final long TAP_SHAPE_WINDOW_MS = 600L;
    static final long SETTLE_DELAY_MS = 300L;
    static final long TRIGGER_DEBOUNCE_MS = 450L;
    static final long CLOSE_COOLDOWN_MS = 2000L;

    enum Action { NONE, OPEN_SOFT_KEYBOARD, ACTIVATE_PHYSICAL_INPUT }

    private boolean enabled = true;
    private int hostCursorShape;
    private boolean hardwareKeyboardAttached;
    private boolean keyboardOpen;
    private long pendingTapDeadlineMs;
    private long settleReadyAtMs = Long.MAX_VALUE;
    private long lastTriggerMs = Long.MIN_VALUE / 4;
    private long lastKeyboardClosedMs = Long.MIN_VALUE / 4;

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) clearPending();
    }

    boolean isEnabled() { return enabled; }

    void setHardwareKeyboardAttached(boolean attached) {
        hardwareKeyboardAttached = attached;
    }

    void setKeyboardOpen(boolean open) {
        if (keyboardOpen && !open) {
            lastKeyboardClosedMs = Math.max(lastKeyboardClosedMs, lastTriggerMs);
        }
        keyboardOpen = open;
        if (open) clearPending();
    }

    void setKeyboardOpen(boolean open, long nowMs) {
        if (keyboardOpen && !open) {
            lastKeyboardClosedMs = nowMs;
        }
        keyboardOpen = open;
        if (open) clearPending();
    }

    int hostCursorShape() { return hostCursorShape; }

    boolean hasPendingTap(long nowMs) {
        return pendingTapDeadlineMs > 0L && nowMs <= pendingTapDeadlineMs;
    }

    void reset() {
        hostCursorShape = 0;
        keyboardOpen = false;
        clearPending();
        lastTriggerMs = Long.MIN_VALUE / 4;
        lastKeyboardClosedMs = Long.MIN_VALUE / 4;
    }

    void clearPending() {
        pendingTapDeadlineMs = 0L;
        settleReadyAtMs = Long.MAX_VALUE;
    }

    void onNonTapInteraction() {
        clearPending();
    }

    /**
     * Schedules an auto-keyboard check for a completed finger tap.
     * Never fires synchronously on t=0 so drag-copy, double-tap, and stale cursor transitions cancel cleanly.
     *
     * @return delay in ms before polling {@link #onSettleTimeout}, or -1 if suppressed.
     */
    long scheduleRemoteTap(long nowMs, boolean viewOnly, boolean gameMode, boolean inMenu) {
        clearPending();
        if (suppressed(nowMs, viewOnly, gameMode, inMenu)) return -1L;
        pendingTapDeadlineMs = nowMs + TAP_SHAPE_WINDOW_MS;
        settleReadyAtMs = nowMs + SETTLE_DELAY_MS;
        return SETTLE_DELAY_MS;
    }

    Action onSettleTimeout(long nowMs, boolean viewOnly, boolean gameMode, boolean inMenu) {
        if (pendingTapDeadlineMs == 0L || nowMs > pendingTapDeadlineMs) {
            clearPending();
            return Action.NONE;
        }
        if (suppressed(nowMs, viewOnly, gameMode, inMenu)) {
            clearPending();
            return Action.NONE;
        }
        if (nowMs < settleReadyAtMs) return Action.NONE;
        if (hostCursorShape == CURSOR_SHAPE_TEXT) {
            clearPending();
            return trigger(nowMs);
        }
        // Keep waiting until pendingTapDeadlineMs for late cursor_state(text) packets.
        settleReadyAtMs = nowMs;
        return Action.NONE;
    }

    Action onHostCursorShapeChanged(int shape, long nowMs, boolean viewOnly, boolean gameMode, boolean inMenu) {
        int previousShape = hostCursorShape;
        hostCursorShape = shape;
        if (suppressed(nowMs, viewOnly, gameMode, inMenu)) {
            clearPending();
            return Action.NONE;
        }
        if (pendingTapDeadlineMs == 0L || nowMs > pendingTapDeadlineMs) {
            clearPending();
            return Action.NONE;
        }
        if (shape != CURSOR_SHAPE_TEXT) {
            // Host moved onto a non-text cursor after the tap; abort stale pending check.
            if (previousShape == CURSOR_SHAPE_TEXT) clearPending();
            return Action.NONE;
        }
        if (nowMs >= settleReadyAtMs) {
            clearPending();
            return trigger(nowMs);
        }
        return Action.NONE;
    }

    private boolean suppressed(long nowMs, boolean viewOnly, boolean gameMode, boolean inMenu) {
        return !enabled || viewOnly || gameMode || inMenu || keyboardOpen
                || (nowMs - lastKeyboardClosedMs < CLOSE_COOLDOWN_MS);
    }

    private Action trigger(long nowMs) {
        if (nowMs - lastTriggerMs < TRIGGER_DEBOUNCE_MS) return Action.NONE;
        if (hardwareKeyboardAttached) {
            lastTriggerMs = nowMs;
            return Action.ACTIVATE_PHYSICAL_INPUT;
        }
        if (keyboardOpen) return Action.NONE;
        lastTriggerMs = nowMs;
        return Action.OPEN_SOFT_KEYBOARD;
    }
}
