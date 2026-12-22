package com.sandrox.tattempo;

import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import java.util.ArrayList;

/** Timing calculations independent of the actuator and the main looper. */
final class PlaybackTimeline {
    private PlaybackTimeline() {}

    /** Recover phase after small delays. Never chase a missed beat or overlap a wide pulse. */
    static long nextBeat(long planned, long actual, int interval, int width) {
        long minimum = Math.max(width + 1, (interval + 1) / 2);
        long aligned = planned + interval;
        return aligned >= actual + minimum ? aligned : actual + Math.max(interval, minimum);
    }

    /** Keep pending events and the unplayed section of a curve. Never fire a past transient again. */
    static HapticPattern tail(HapticPattern pattern, long elapsed) {
        if (pattern == null || elapsed >= pattern.durationMs)
            return null;
        int offset = (int) elapsed;
        ArrayList<Event> events = new ArrayList<>();
        for (Event e : pattern.events) {
            if (e.endMs() <= offset)
                continue;
            int start = e.startMs - offset;
            if (e.isPulse()) {
                if (start > 0)
                    events.add(Event.pulse(start, e.points.get(0).intensity, e.sharpness, e.durationMs));
            } else if (start >= 0) {
                events.add(Event.continuous(start, e.sharpness, e.points.toArray(new Point[0])));
            } else {
                int cut = -start;
                ArrayList<Point> points = new ArrayList<>();
                double level = e.intensityAt(cut);
                points.add(new Point(0, level, e.sharpnessAt(cut)));
                boolean nonzero = level > 0;
                for (Point p : e.points) {
                    if (p.timeMs <= cut)
                        continue;
                    points.add(new Point(p.timeMs - cut, p.intensity, p.sharpness));
                    nonzero |= p.intensity > 0;
                }
                if (nonzero)
                    events.add(Event.continuous(0, e.sharpness, points.toArray(new Point[0])));
            }
        }
        return events.isEmpty() ? null : new HapticPattern(events.toArray(new Event[0]));
    }
}
