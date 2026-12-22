package com.sandrox.tattempo;

import java.util.*;

/** Immutable monophonic timeline. All times are in milliseconds, measured from pattern start. */
public final class HapticPattern {
    public static final int MAX_DURATION_MS = 30000;
    public static final int PULSE_MS = 20;

    /** A control point relative to the start of one continuous event. Zero intensity is silence. */
    public static final class Point {
        public final int timeMs;
        public final double intensity;

        public Point(int timeMs, double intensity) {
            require(timeMs >= 0 && timeMs <= MAX_DURATION_MS, "timeMs");
            unit(intensity, "intensity");
            this.timeMs = timeMs;
            this.intensity = intensity;
        }
    }

    /** A pulse reserves 20 ms of timeline space. Actual impulse duration is device dependent. */
    public static final class Event {
        public final int startMs, durationMs;
        public final double sharpness;
        public final List<Point> points;

        private Event(int startMs, double sharpness, boolean pulse, Point... input) {
            require(startMs >= 0 && startMs <= MAX_DURATION_MS, "startMs");
            unit(sharpness, "sharpness");
            require(pulse || (input.length >= 2 && input.length <= 16), "pointCount");
            points = Collections.unmodifiableList(Arrays.asList(input.clone()));
            require(points.get(0).timeMs == 0, "curveOrigin");
            boolean nonzero = false;
            int previous = -PULSE_MS;
            for (Point point : points) {
                require(point.timeMs - previous >= PULSE_MS, "pointSpacing");
                previous = point.timeMs;
                nonzero |= point.intensity > 0;
            }
            require(nonzero, "silentEvent");
            this.startMs = startMs;
            this.sharpness = sharpness;
            durationMs = pulse ? PULSE_MS : previous;
            require(startMs + durationMs <= MAX_DURATION_MS, "durationMs");
        }
        public static Event pulse(int startMs, double intensity, double sharpness) {
            return new Event(startMs, sharpness, true, new Point(0, intensity));
        }
        /** Piecewise linear intensity, with the last point defining the duration. */
        public static Event continuous(int startMs, double sharpness, Point... points) {
            return new Event(startMs, sharpness, false, points);
        }
        public boolean isPulse() {
            return points.size() == 1;
        }
        public int endMs() {
            return startMs + durationMs;
        }

        /** Interpolate the design amplitude within the event, including its last control point. */
        public double intensityAt(int elapsedMs) {
            require(elapsedMs >= 0 && elapsedMs <= durationMs, "elapsedMs");
            Point a = points.get(0);
            for (int i = 1; i < points.size(); i++) {
                Point b = points.get(i);
                if (elapsedMs == b.timeMs)
                    return b.intensity;
                if (elapsedMs < b.timeMs)
                    return a.intensity
                        + (b.intensity - a.intensity) * (elapsedMs - a.timeMs) / (b.timeMs - a.timeMs);
                a = b;
            }
            return a.intensity;
        }
    }

    public final List<Event> events;
    public final int durationMs;

    /** Events must already be ordered. Overlap is rejected instead of mixing or clipping. */
    public HapticPattern(Event... input) {
        require(input.length >= 1 && input.length <= 32, "eventCount");
        events = Collections.unmodifiableList(Arrays.asList(input.clone()));
        int previousEnd = 0;
        for (Event event : events) {
            require(event.startMs >= previousEnd, "overlap");
            previousEnd = event.endMs();
        }
        durationMs = previousEnd;
    }

    static void unit(double value, String name) {
        require(value >= 0 && value <= 1, name);
    }
    static void require(boolean valid, String name) {
        if (!valid)
            throw new IllegalArgumentException(name);
    }
}
