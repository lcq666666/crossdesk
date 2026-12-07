package cn.crossdesk.mobile;

/**
 * Accumulates fractional hardware wheel deltas (supporting sub-notch scroll events,
 * natural scroll reversal, sensitivity scaling, and 1/120 precise wheel units).
 */
final class HardwareWheelAccumulator {
    static final int NOTCH_UNITS = 120;
    static final int MAX_WIRE_DELTA = 32767;

    static final class Result {
        final int stepsX;
        final int stepsY;
        final int deltaX;
        final int deltaY;

        Result(int stepsX, int stepsY, int deltaX, int deltaY) {
            this.stepsX = stepsX;
            this.stepsY = stepsY;
            this.deltaX = deltaX;
            this.deltaY = deltaY;
        }

        boolean isEmpty() {
            return stepsX == 0 && stepsY == 0 && deltaX == 0 && deltaY == 0;
        }
    }

    private float remainderX;
    private float remainderY;
    private float sensitivity = 1.0f;
    private boolean naturalScroll;
    private int activeDeviceId = Integer.MIN_VALUE;

    void setSensitivity(float value) {
        if (!Float.isFinite(value)) return;
        sensitivity = Math.max(0.25f, Math.min(3.0f, value));
    }

    float getSensitivity() { return sensitivity; }

    void setNaturalScroll(boolean enabled) {
        if (naturalScroll == enabled) return;
        naturalScroll = enabled;
        reset();
    }

    boolean isNaturalScroll() { return naturalScroll; }

    void onDeviceChanged(int deviceId) {
        if (deviceId == Integer.MIN_VALUE || deviceId == activeDeviceId) return;
        activeDeviceId = deviceId;
        reset();
    }

    void reset() {
        remainderX = 0f;
        remainderY = 0f;
    }

    Result accumulate(float rawDx, float rawDy, boolean preciseSupported) {
        if (!Float.isFinite(rawDx) || !Float.isFinite(rawDy)) return null;
        float sign = naturalScroll ? -1f : 1f;
        float scale = sensitivity * sign * (preciseSupported ? NOTCH_UNITS : 1f);
        float scaledX = rawDx * scale;
        float scaledY = rawDy * scale;

        // Clear opposing sub-unit residual immediately on direction reversal.
        if (scaledX != 0f && remainderX != 0f && (scaledX > 0f) != (remainderX > 0f)) remainderX = 0f;
        if (scaledY != 0f && remainderY != 0f && (scaledY > 0f) != (remainderY > 0f)) remainderY = 0f;

        remainderX += scaledX;
        remainderY += scaledY;

        int outX = extractUnit(remainderX, preciseSupported ? MAX_WIRE_DELTA : Integer.MAX_VALUE);
        int outY = extractUnit(remainderY, preciseSupported ? MAX_WIRE_DELTA : Integer.MAX_VALUE);
        remainderX -= outX;
        remainderY -= outY;

        if (outX == 0 && outY == 0) return null;
        return preciseSupported ? new Result(0, 0, outX, outY) : new Result(outX, outY, 0, 0);
    }

    private static int extractUnit(float value, int limit) {
        int truncated = (int) value;
        if (truncated > limit) return limit;
        if (truncated < -limit) return -limit;
        return truncated;
    }
}
