package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPlayer.Route;

import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import java.util.Arrays;

/** Resolve before touching the vibrator. No trial playback on unsupported features. */
final class RenderPlan {
    private RenderPlan() {}
    static Route select(HapticPattern pattern, Capabilities device) {
        if (!device.available)
            throw new HapticPlayer.Rejected(HapticPlayer.Rejection.UNSUPPORTED);
        if (pattern.events.size() == 1 && canEnvelope(pattern.events.get(0), device.envelope))
            return Route.ENVELOPE;
        if (canCompose(pattern, device))
            return Route.PRIMITIVES;
        return device.amplitude ? Route.AMPLITUDE : Route.ON_OFF;
    }

    static Integer primitiveDuration(Event event, Capabilities device) {
        return event.sharpness >= .5 ? device.tickMs : device.clickMs;
    }
    private static boolean canCompose(HapticPattern pattern, Capabilities device) {
        int end = 0;
        for (Event event : pattern.events) {
            Integer length = primitiveDuration(event, device);
            if (!event.isPulse() || length == null || length <= 0 || end > event.startMs)
                return false;
            end = event.startMs + length;
        }
        return end <= pattern.durationMs;
    }

    private static boolean canEnvelope(Event event, Capabilities.EnvelopeLimits limits) {
        if (limits == null || event.startMs != 0 || event.isPulse()
            || event.durationMs > limits.maxDurationMs || event.points.size() - 1 > limits.maxPoints
            || event.points.get(0).intensity != 0
            || event.points.get(event.points.size() - 1).intensity != 0)
            return false;
        int at = 0;
        for (int i = 1; i < event.points.size(); i++) {
            int next = event.points.get(i).timeMs;
            if (next - at < limits.minStepMs || next - at > limits.maxStepMs)
                return false;
            at = next;
        }
        return true;
    }

    /** Sample each segment separately so silence, boundaries and total duration survive quantization. */
    static final class Wave {
        private long[] lengths = new long[16];
        private int[] levels = new int[16];
        private int size;
        long[] timings() {
            return Arrays.copyOf(lengths, size);
        }
        int[] amplitudes() {
            return Arrays.copyOf(levels, size);
        }

        private void append(int ms, double intensity, boolean amplitude) {
            if (ms == 0)
                return;
            int value = intensity == 0 ? 0
                : amplitude            ? Math.max(1, (int) Math.round(intensity * 255))
                                       : -1;
            if (size > 0 && levels[size - 1] == value) {
                lengths[size - 1] += ms;
                return;
            }
            if (size == lengths.length) {
                lengths = Arrays.copyOf(lengths, size * 2);
                levels = Arrays.copyOf(levels, size * 2);
            }
            lengths[size] = ms;
            levels[size++] = value;
        }

        Wave(HapticPattern pattern, boolean amplitude) {
            int cursor = 0;
            for (Event e : pattern.events) {
                append(e.startMs - cursor, 0, amplitude);
                if (e.isPulse())
                    append(e.durationMs, e.points.get(0).intensity, amplitude);
                else
                    for (int i = 1; i < e.points.size(); i++) {
                        Point a = e.points.get(i - 1), b = e.points.get(i);
                        int step = amplitude && a.intensity != b.intensity ? 10 : b.timeMs - a.timeMs;
                        for (int t = a.timeMs; t < b.timeMs; t += step) {
                            int length = Math.min(step, b.timeMs - t);
                            append(length, e.intensityAt(t + length / 2), amplitude);
                        }
                    }
                cursor = e.endMs();
            }
        }
    }
}
