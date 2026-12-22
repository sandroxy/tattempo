package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPattern.*;
import static com.sandrox.tattempo.HapticPlan.Loss.*;
import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class CompositionTest {
    private final Capabilities binary = new Capabilities(true, false, null, null, null);
    private final Capabilities amplitude = new Capabilities(true, true, null, null, null);

    @Test
    public void densePulsesPreserveRestsAndReportCollisions() {
        HapticPattern train = pulseTrain(24, 20, 7, .9, .2);
        assertEquals(467, train.durationMs);
        for (Capabilities c : new Capabilities[] {binary, amplitude}) {
            HapticPlan plan = new HapticPlan(train, c);
            assertEquals(47, plan.wave.timings().length);
            assertFalse(plan.losses.contains(BOUNDARIES_MERGED));
            for (int i = 0; i < 47; i++) assertEquals(i % 2 == 0 ? 7 : 13, plan.wave.timings()[i]);
            HapticPattern adjacent = new HapticPattern(Event.pulse(0, .9, .2), Event.pulse(20, .9, .2));
            assertTrue(new HapticPlan(adjacent, c).losses.contains(BOUNDARIES_MERGED));
        }
        HapticPattern softer = train.scaled(1, .4);
        assertTrue(new HapticPlan(train, binary).sameCommandsAs(new HapticPlan(softer, binary)));
        assertFalse(new HapticPlan(train, amplitude).sameCommandsAs(new HapticPlan(softer, amplitude)));
        assertThrows(IllegalArgumentException.class, () -> pulseTrain(2, 20, 20, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> Event.pulse(10, 1, 1, Integer.MAX_VALUE));
    }
    @Test
    public void curvesResolveSharpnessAndShortRamps() {
        Event curve = Event.continuous(4, .2, new Point(0, 0), new Point(1, 1, .8), new Point(3, 0, .4));
        HapticPattern pattern = new HapticPattern(curve);
        assertEquals(.6, curve.sharpnessAt(2), 1e-9);
        assertEquals(.5, curve.intensityAt(2), 1e-9);
        assertArrayEquals(new long[] {4, 3}, new HapticPlan(pattern, amplitude).wave.timings());
        assertEquals(2, pattern.scaled(2, .5).events.get(0).startMs);
        assertThrows(IllegalArgumentException.class, () -> pattern.scaled(12, 1));
        assertThrows(IllegalArgumentException.class, () -> pattern.scaled(Double.MIN_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> pattern.scaled(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Point(1, 1, Double.POSITIVE_INFINITY));
    }
    @Test
    public void envelopeRespectsSegmentsSilenceAndCapacity() {
        Event a = Event.continuous(0, .1, new Point(0, 0), new Point(99, 1, .9), new Point(120, 0));
        Event b = Event.continuous(155, .5, new Point(0, 0), new Point(50, 1), new Point(100, 0));
        HapticPattern effect = new HapticPattern(a, b);
        Capabilities ok =
            new Capabilities(true, true, null, null, new Capabilities.EnvelopeLimits(6, 20, 50, 300));
        HapticPlan plan = new HapticPlan(effect, ok);
        assertEquals(HapticPlayer.Route.ENVELOPE, plan.route);
        assertArrayEquals(new int[] {49, 50, 21, 35, 50, 50}, plan.envelope.steps);
        assertEquals(.9, plan.envelope.sharpness[2], 1e-5);
        assertEquals(0, plan.envelope.intensities[3], 0);
        assertTrue(plan.sameCommandsAs(new HapticPlan(effect, ok)));
        assertFalse(plan.sameCommandsAs(new HapticPlan(effect.scaled(1, .6), ok)));
        Capabilities limited =
            new Capabilities(true, true, null, null, new Capabilities.EnvelopeLimits(5, 20, 50, 300));
        assertEquals(HapticPlayer.Route.AMPLITUDE, new HapticPlan(effect, limited).route);
    }
    @Test
    public void generatedTimelinesRespectAbsoluteRounding() {
        for (int i = 0; i < 5000; i++) {
            int count = 1 + i % 32, period = 31 + i * 31 % 770, width = 5 + i % 23;
            HapticPattern p = pulseTrain(count, period, width, .6, .8).scaled(1.25, 2);
            assertEquals((int) Math.round(((count - 1) * period + width) / 1.25), p.durationMs);
            assertEquals(1, p.events.get(0).intensityAt(0), 0);
            HapticPlan plan = new HapticPlan(p, i % 2 == 0 ? amplitude : binary);
            assertEquals(count * 2 - 1, plan.wave.timings().length);
            assertEquals(p.durationMs, Arrays.stream(plan.wave.timings()).sum());
            assertThrows(IllegalArgumentException.class, () -> pulseTrain(count, period, period, .6, .8));
        }
    }
}
