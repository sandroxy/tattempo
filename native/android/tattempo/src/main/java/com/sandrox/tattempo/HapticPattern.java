package com.sandrox.tattempo;

import java.util.*;

/** Immutable monophonic timeline. Times are integer milliseconds. */
public final class HapticPattern {
    public static final int MAX_DURATION_MS = 30000;
    public static final int PULSE_MS = 20;
    public static final int MAX_EVENTS = 32;
    public static final int MAX_POINTS = 16;

    /** A missing sharpness uses the event's default at this point. */
    public static final class Point {
        public final int timeMs;
        public final double intensity;
        public final Double sharpness;

        public Point(int timeMs, double intensity) {
            this(timeMs, intensity, null);
        }

        public Point(int timeMs, double intensity, Double sharpness) {
            require(timeMs >= 0 && timeMs <= MAX_DURATION_MS, "timeMs");
            unit(intensity, "intensity");
            if (sharpness != null)
                unit(sharpness, "sharpness");
            this.timeMs = timeMs;
            this.intensity = intensity;
            this.sharpness = sharpness;
        }
    }

    public static final class Event {
        public final int startMs, durationMs;
        public final double sharpness;
        public final List<Point> points;

        private Event(int startMs, double sharpness, int widthMs, Point... input) {
            require(startMs >= 0 && startMs <= MAX_DURATION_MS, "startMs");
            unit(sharpness, "sharpness");
            points = Collections.unmodifiableList(Arrays.asList(input.clone()));
            require(points.get(0).timeMs == 0, "curveOrigin");
            int previous = -1;
            boolean nonzero = false;
            for (Point point : points) {
                require(point.timeMs > previous, "pointSpacing");
                previous = point.timeMs;
                nonzero |= point.intensity > 0;
            }
            require(nonzero, "silentEvent");
            this.startMs = startMs;
            this.sharpness = sharpness;
            durationMs = isPulse() ? widthMs : previous;
            require(durationMs > 0 && durationMs <= MAX_DURATION_MS - startMs, "durationMs");
        }

        public static Event pulse(int startMs, double intensity, double sharpness) {
            return pulse(startMs, intensity, sharpness, PULSE_MS);
        }

        /**
         * Width reserves timeline space and controls waveform on-time. Native impulses have
         * device-specific lengths.
         */
        public static Event pulse(int startMs, double intensity, double sharpness, int widthMs) {
            return new Event(startMs, sharpness, widthMs, new Point(0, intensity));
        }

        /** The last control point determines duration. All point times are relative to this event. */
        public static Event continuous(int startMs, double sharpness, Point... points) {
            require(points.length >= 2 && points.length <= MAX_POINTS, "pointCount");
            return new Event(startMs, sharpness, 0, points);
        }
        public boolean isPulse() {
            return points.size() == 1;
        }
        public int endMs() {
            return startMs + durationMs;
        }
        public double intensityAt(int elapsedMs) {
            return interpolate(elapsedMs, false);
        }
        public double sharpnessAt(int elapsedMs) {
            return interpolate(elapsedMs, true);
        }
        double value(Point p, boolean crispness) {
            return crispness ? (p.sharpness == null ? sharpness : p.sharpness) : p.intensity;
        }
        private double interpolate(int ms, boolean crispness) {
            require(ms >= 0 && ms <= durationMs, "elapsedMs");
            Point a = points.get(0);
            for (int i = 1; i < points.size(); i++) {
                Point b = points.get(i);
                if (ms == b.timeMs)
                    return value(b, crispness);
                if (ms < b.timeMs) {
                    double t = (ms - a.timeMs) / (double) (b.timeMs - a.timeMs);
                    return value(a, crispness) * (1 - t) + value(b, crispness) * t;
                }
                a = b;
            }
            return value(a, crispness);
        }
    }

    public final List<Event> events;
    public final int durationMs;
    /** Input order is preserved. Overlapping events are rejected. */
    public HapticPattern(Event... input) {
        require(input.length >= 1 && input.length <= MAX_EVENTS, "eventCount");
        events = Collections.unmodifiableList(Arrays.asList(input.clone()));
        int previousEnd = 0;
        for (Event event : events) {
            require(event.startMs >= previousEnd, "overlap");
            previousEnd = event.endMs();
        }
        durationMs = previousEnd;
    }

    /** Build a finite burst. A positive off-time separates neighboring pulses even on binary actuators. */
    public static HapticPattern pulseTrain(
        int count, int intervalMs, int widthMs, double intensity, double sharpness) {
        require(count >= 1 && count <= MAX_EVENTS, "eventCount");
        require(widthMs > 0 && widthMs < intervalMs && intervalMs <= MAX_DURATION_MS, "intervalMs");
        Event[] events = new Event[count];
        for (int i = 0; i < count; i++)
            events[i] = Event.pulse(i * intervalMs, intensity, sharpness, widthMs);
        return new HapticPattern(events);
    }

    /** Scale absolute time anchors once to avoid cumulative rounding. Gain saturates at unity. */
    public HapticPattern scaled(double speed, double gain) {
        require(Double.isFinite(speed) && speed > 0, "speed");
        require(Double.isFinite(gain) && gain > 0, "gain");
        if (speed == 1 && gain == 1)
            return this;
        Event[] output = new Event[events.size()];
        for (int i = 0; i < output.length; i++) {
            Event e = events.get(i);
            int start = scaledTime(e.startMs, speed);
            if (e.isPulse()) {
                output[i] = Event.pulse(start, Math.min(1, e.points.get(0).intensity * gain), e.sharpness,
                    scaledTime(e.endMs(), speed) - start);
            } else {
                Point[] points = new Point[e.points.size()];
                for (int k = 0; k < points.length; k++) {
                    Point p = e.points.get(k);
                    points[k] = new Point(scaledTime(e.startMs + p.timeMs, speed) - start,
                        Math.min(1, p.intensity * gain), p.sharpness);
                }
                output[i] = Event.continuous(start, e.sharpness, points);
            }
        }
        return new HapticPattern(output);
    }
    private static int scaledTime(int ms, double speed) {
        long result = Math.round(ms / speed);
        require(result <= MAX_DURATION_MS, "durationMs");
        return (int) result;
    }
    static void unit(double value, String name) {
        require(value >= 0 && value <= 1, name);
    }
    static void require(boolean valid, String name) {
        if (!valid)
            throw new IllegalArgumentException(name);
    }
}
