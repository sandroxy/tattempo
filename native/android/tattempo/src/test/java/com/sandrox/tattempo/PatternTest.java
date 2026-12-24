package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPattern.Event.*;
import static org.junit.Assert.*;

import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import org.junit.Test;

public class PatternTest {
    @Test
    public void timeline() {
        Point[] input = {new Point(0, 0), new Point(40, 1), new Point(180, 0)};
        Event event = continuous(100, .8, input);
        input[0] = null;
        assertEquals(.5, event.intensityAt(20), 1e-8);
        assertEquals(.75, event.intensityAt(75), 1e-8);
        assertEquals(0, event.intensityAt(180), 0);
        assertEquals(300, new HapticPattern(event, pulse(280, 1, 1)).durationMs);
        assertEquals(30000, new HapticPattern(pulse(29980, 1, 1)).durationMs);
        assertThrows(UnsupportedOperationException.class, () -> event.points.clear());
    }

    @Test
    public void invalidInputs() {
        reject("eventCount", () -> new HapticPattern());
        reject("pointCount", () -> continuous(0, 1, new Point(0, 1)));
        reject("curveOrigin", () -> continuous(0, 1, new Point(1, 1), new Point(50, 1)));
        reject("pointSpacing", () -> continuous(0, 1, new Point(0, 1), new Point(0, 1)));
        reject("overlap", () -> new HapticPattern(pulse(0, 1, 1), pulse(19, 1, 1)));
        reject("startMs", () -> pulse(Integer.MAX_VALUE, 1, 1));
        reject("durationMs", () -> pulse(29981, 1, 1));
        reject("intensity", () -> pulse(0, Double.NaN, 0));
        reject("sharpness", () -> pulse(0, 1, Double.POSITIVE_INFINITY));
        reject("silentEvent", () -> pulse(0, 0, 0));
        reject("elapsedMs", () -> pulse(0, 1, 1).intensityAt(21));
    }
    private void reject(String name, Runnable operation) {
        assertEquals(name, assertThrows(IllegalArgumentException.class, operation::run).getMessage());
    }
    @Test
    public void catalog() {
        assertArrayEquals(new int[] {20, 165, 940, 500, 500, 700, 880, 535, 860, 560, 880, 540, 300, 500},
            java.util.Arrays.stream(Preset.values()).mapToInt(p -> p.pattern.durationMs).toArray());
    }
}
