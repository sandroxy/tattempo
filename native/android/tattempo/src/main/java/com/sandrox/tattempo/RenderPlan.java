package com.sandrox.tattempo;

import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import java.util.Arrays;

/** Resolve before touching the vibrator. No trial playback on unsupported features. */
final class RenderPlan {
    private RenderPlan() {}
    static Integer primitiveDuration(Event event, Capabilities device) {
        return event.sharpness >= .5 ? device.tickMs : device.clickMs;
    }
    static boolean canCompose(HapticPattern pattern, Capabilities device) {
        int end = 0;
        for (Event event : pattern.events) {
            Integer length = primitiveDuration(event, device);
            if (!event.isPulse() || length == null || length <= 0 || length > event.durationMs
                || (float) event.points.get(0).intensity == 0 || end > event.startMs)
                return false;
            end = event.startMs + length;
        }
        return end <= pattern.durationMs;
    }

    /** Native knots include transitions through silence and any subdivisions required by the device. */
    static final class Envelope {
        final int[] steps;
        final float[] intensities, sharpness;
        int size;
        Envelope(int capacity) {
            steps = new int[capacity];
            intensities = new float[capacity];
            sharpness = new float[capacity + 1];
        }
        boolean segment(int ms, double intensity, double crispness, Capabilities.EnvelopeLimits limits) {
            if (ms == 0)
                return true;
            int parts = (int) (1 + (ms - 1) / limits.maxStepMs);
            if (parts > steps.length - size || ms / parts < limits.minStepMs)
                return false;
            float startIntensity = size == 0 ? 0 : intensities[size - 1];
            float startSharpness = sharpness[size];
            int previous = 0;
            for (int i = 1; i <= parts; i++) {
                int time = (int) ((long) ms * i / parts);
                double t = time / (double) ms;
                steps[size] = time - previous;
                intensities[size] = (float) (startIntensity * (1 - t) + intensity * t);
                sharpness[++size] = (float) (startSharpness * (1 - t) + crispness * t);
                previous = time;
            }
            return true;
        }
        boolean sameCommandsAs(Envelope other) {
            return size == other.size && Arrays.equals(steps, other.steps)
                && Arrays.equals(intensities, other.intensities)
                && Arrays.equals(sharpness, other.sharpness);
        }
    }

    static Envelope envelope(HapticPattern pattern, Capabilities.EnvelopeLimits limits) {
        if (limits == null || pattern.durationMs > limits.maxDurationMs || limits.maxPoints < 1
            || limits.maxStepMs < 1)
            return null;
        Event first = pattern.events.get(0);
        if (first.isPulse())
            return null;
        Envelope result = new Envelope(Math.min(limits.maxPoints, pattern.durationMs));
        result.sharpness[0] = (float) first.sharpnessAt(0);
        int cursor = 0;
        for (Event e : pattern.events) {
            if (e.isPulse() || e.points.get(0).intensity != 0
                || e.points.get(e.points.size() - 1).intensity != 0)
                return null;
            double initial = e.sharpnessAt(0);
            if (e.startMs == cursor && result.sharpness[result.size] != (float) initial)
                return null;
            if (!result.segment(e.startMs - cursor, 0, initial, limits))
                return null;
            int at = 0;
            for (int i = 1; i < e.points.size(); i++) {
                Point point = e.points.get(i);
                if (!result.segment(point.timeMs - at, point.intensity,
                        point.sharpness == null ? e.sharpness : point.sharpness, limits))
                    return null;
                at = point.timeMs;
            }
            cursor = e.endMs();
        }
        return result;
    }

    /** Sample each segment separately so silence, boundaries and total duration survive quantization. */
    static final class Wave {
        private long[] lengths = new long[16];
        private int[] levels = new int[16];
        private int size;
        boolean merged;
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
                if (size > 0 && levels[size - 1] != 0
                    && (e.isPulse() || e.points.get(0).intensity > 0 || e.points.get(1).intensity > 0))
                    merged = true;
                if (e.isPulse())
                    append(e.durationMs, e.points.get(0).intensity, amplitude);
                else
                    for (int i = 1; i < e.points.size(); i++) {
                        Point a = e.points.get(i - 1), b = e.points.get(i);
                        int step = amplitude && a.intensity != b.intensity ? 10 : b.timeMs - a.timeMs;
                        for (int t = a.timeMs; t < b.timeMs; t += step) {
                            int length = Math.min(step, b.timeMs - t);
                            // Integrate the segment at its true midpoint, including a one-millisecond ramp.
                            double fraction = (t - a.timeMs + length * 0.5) / (b.timeMs - a.timeMs);
                            append(
                                length, a.intensity * (1 - fraction) + b.intensity * fraction, amplitude);
                        }
                    }
                cursor = e.endMs();
            }
        }
    }
}
