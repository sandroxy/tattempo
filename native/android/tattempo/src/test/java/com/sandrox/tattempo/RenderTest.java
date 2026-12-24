package com.sandrox.tattempo;
import static com.sandrox.tattempo.HapticPattern.Event.*;
import static com.sandrox.tattempo.HapticPlayer.Route.*;
import static org.junit.Assert.*;

import com.sandrox.tattempo.HapticPattern.Point;
import org.junit.Test;

public class RenderTest {
    private static HapticPlayer.Route select(HapticPattern p, Capabilities c) {
        return new HapticPlan(p, c).route;
    }
    @Test
    public void routeByActualSupport() {
        Capabilities all =
            new Capabilities(true, true, 18, 9, new Capabilities.EnvelopeLimits(16, 20, 1000, 2000));
        assertEquals(ENVELOPE, select(Preset.RISE.pattern, all));
        assertEquals(PRIMITIVES, select(Preset.HEARTBEAT.pattern, all));
        assertEquals(AMPLITUDE, select(Preset.ECHO.pattern, all));
        Capabilities partial =
            new Capabilities(true, true, 24, null, new Capabilities.EnvelopeLimits(3, 20, 200, 2000));
        assertEquals(AMPLITUDE, select(Preset.SWELL.pattern, partial));
        assertEquals(AMPLITUDE, select(Preset.DOUBLE_TAP.pattern, partial));
        assertEquals(AMPLITUDE, select(Preset.HEARTBEAT.pattern, partial));
        assertEquals(ON_OFF, select(Preset.ECHO.pattern, new Capabilities(true, false, null, null, null)));
        assertThrows(HapticPlayer.Rejected.class,
            () -> select(Preset.TAP.pattern, new Capabilities(false, false, null, null, null)));
    }
    @Test
    public void catalogPreservesRestsOnBinaryActuators() {
        Capabilities binary = new Capabilities(true, false, null, null, null);
        HapticPlan charge = new HapticPlan(Preset.CHARGE.pattern, binary);
        assertArrayEquals(new long[] {430, 110, 20}, charge.wave.timings());
        assertArrayEquals(new int[] {-1, 0, -1}, charge.wave.amplitudes());
        assertArrayEquals(new long[] {20, 105, 20, 135, 260},
            new HapticPlan(Preset.ACCENT.pattern, binary).wave.timings());
        assertFalse(new HapticPlan(Preset.BOUNCE.pattern, binary)
                        .sameCommandsAs(new HapticPlan(Preset.ACCELERATE.pattern, binary)));
        assertEquals(13, new HapticPlan(Preset.FLUTTER.pattern, binary).wave.timings().length);
        // Without amplitude control a plateau and a ramp of the same length collapse to one buzz.
        HapticPlan sustain = new HapticPlan(Preset.SUSTAIN.pattern, binary);
        assertTrue(sustain.losses.contains(HapticPlan.Loss.INTENSITY_BINARY));
        assertTrue(sustain.sameCommandsAs(new HapticPlan(Preset.RISE.pattern, binary)));
        assertTrue(sustain.sameCommandsAs(new HapticPlan(Preset.FALL.pattern, binary)));
    }
    @Test
    public void amplitudeKeepsPresetCommandsDistinct() {
        Capabilities amplitude = new Capabilities(true, true, null, null, null);
        for (Preset a : Preset.values())
            for (Preset b : Preset.values())
                if (a.ordinal() < b.ordinal())
                    assertFalse(a + " and " + b, new HapticPlan(a.pattern, amplitude)
                        .sameCommandsAs(new HapticPlan(b.pattern, amplitude)));
    }
    @Test
    public void sampledWaveformsRespectSilenceAndTime() {
        HapticPattern p = new HapticPattern(pulse(17, .5, 1),
            continuous(67, 0, new Point(0, 0), new Point(20, 1), new Point(40, 0), new Point(61, 0)));
        RenderPlan.Wave wave = new RenderPlan.Wave(p, true);
        assertArrayEquals(new long[] {17, 20, 30, 10, 20, 10, 21}, wave.timings());
        assertArrayEquals(new int[] {0, 128, 0, 64, 191, 64, 0}, wave.amplitudes());
        RenderPlan.Wave simple = new RenderPlan.Wave(p, false);
        assertArrayEquals(new long[] {17, 20, 30, 40, 21}, simple.timings());
        assertArrayEquals(new int[] {0, -1, 0, -1, 0}, simple.amplitudes());
        for (Preset preset : Preset.values())
            for (boolean detailed : new boolean[] {true, false}) {
                long[] timings = new RenderPlan.Wave(preset.pattern, detailed).timings();
                assertEquals(preset.pattern.durationMs, java.util.Arrays.stream(timings).sum());
            }
    }
}
