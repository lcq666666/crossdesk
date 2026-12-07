package cn.crossdesk.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class HardwareWheelAccumulatorTest {

    @Test
    public void preciseModeConvertsFractionalNotchesWithoutLoss() {
        HardwareWheelAccumulator acc = new HardwareWheelAccumulator();
        HardwareWheelAccumulator.Result r1 = acc.accumulate(0f, -0.25f, true);
        assertNotNull(r1);
        assertEquals(0, r1.stepsY);
        assertEquals(-30, r1.deltaY);

        HardwareWheelAccumulator.Result r2 = acc.accumulate(0f, -0.5f, true);
        assertNotNull(r2);
        assertEquals(-60, r2.deltaY);

        HardwareWheelAccumulator.Result r3 = acc.accumulate(0.5f, 0f, true);
        assertNotNull(r3);
        assertEquals(60, r3.deltaX);
        assertEquals(0, r3.deltaY);
    }

    @Test
    public void legacyModeAccumulatesFractionalStepsUntilFullNotch() {
        HardwareWheelAccumulator acc = new HardwareWheelAccumulator();
        assertNull(acc.accumulate(0f, 0.4f, false));
        assertNull(acc.accumulate(0f, 0.4f, false));
        HardwareWheelAccumulator.Result r = acc.accumulate(0f, 0.4f, false);
        assertNotNull(r);
        assertEquals(1, r.stepsY);
        assertEquals(0, r.deltaY);
    }

    @Test
    public void directionReversalDropsStaleOpposingResidualImmediately() {
        HardwareWheelAccumulator acc = new HardwareWheelAccumulator();
        assertNull(acc.accumulate(0f, -0.6f, false));
        HardwareWheelAccumulator.Result r = acc.accumulate(0f, 1.0f, false);
        assertNotNull(r);
        assertEquals(1, r.stepsY);
    }

    @Test
    public void sensitivityAndNaturalScrollAffectOutputAndClampAtWireLimit() {
        HardwareWheelAccumulator acc = new HardwareWheelAccumulator();
        acc.setSensitivity(1.5f);
        acc.setNaturalScroll(true);

        HardwareWheelAccumulator.Result r = acc.accumulate(0f, 1.0f, true);
        assertNotNull(r);
        assertEquals(-180, r.deltaY);

        HardwareWheelAccumulator.Result huge = acc.accumulate(0f, -1000f, true);
        assertNotNull(huge);
        assertEquals(HardwareWheelAccumulator.MAX_WIRE_DELTA, huge.deltaY);
    }

    @Test
    public void deviceSwitchClearsRemainder() {
        HardwareWheelAccumulator acc = new HardwareWheelAccumulator();
        acc.onDeviceChanged(10);
        assertNull(acc.accumulate(0f, 0.8f, false));
        acc.onDeviceChanged(20);
        assertNull(acc.accumulate(0f, 0.5f, false));
    }
}
