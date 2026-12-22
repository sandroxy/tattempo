package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPattern.require;

import android.content.Context;
import java.util.Objects;

/**
 * One foreground playback channel. Keep one per application and access it on the main thread.
 * Call setActive(false) on loss of foreground and close when the owner is destroyed.
 * A submission records a software request, never a measurement of physical feedback.
 */
public final class HapticPlayer implements AutoCloseable {
    public enum Priority { NORMAL, IMPORTANT }
    public enum Status { RUNNING, PAUSED, TIMELINE_ENDED, STOPPED, REPLACED, INACTIVE, FAILED, CLOSED }
    public enum Route { PRIMITIVES, ENVELOPE, AMPLITUDE, ON_OFF }
    public enum Rejection { CLOSED, INACTIVE, BUSY, UNSUPPORTED, NOT_CURRENT_RHYTHM, NOT_CURRENT_LOOP }

    /** A rejected request never takes ownership. Platform exceptions remain available on Playback. */
    public static final class Rejected extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        public final Rejection reason;
        Rejected(Rejection reason) {
            super(reason.name());
            this.reason = reason;
        }
    }

    /** Target spacing between consecutive pulse starts, in milliseconds. */
    public static final class Rhythm {
        public final int intervalMs;
        public final HapticPattern pulse;
        public Rhythm(int intervalMs, double intensity, double sharpness) {
            this(intervalMs, intensity, sharpness, Math.min(HapticPattern.PULSE_MS, intervalMs / 2));
        }
        public Rhythm(int intervalMs, double intensity, double sharpness, int widthMs) {
            require(intervalMs >= 20 && intervalMs <= 3000, "intervalMs");
            require(widthMs > 0 && widthMs < intervalMs, "widthMs");
            this.intervalMs = intervalMs;
            pulse = new HapticPattern(HapticPattern.Event.pulse(0, intensity, sharpness, widthMs));
        }
    }

    private enum Mode { FINITE, LOOP, RHYTHM }
    /** Identity is used to reject stale updates and make stop safe after a replacement. */
    public static final class Playback {
        public final Priority priority;
        private Status status = Status.RUNNING;
        private final Mode mode;
        private HapticPattern pattern, inFlight, tail;
        private long due, pausedAt, roundEnd, maxLateness;
        private boolean scheduled;
        private int remaining, spacing, lastWidth;
        private long count, first, last, planned;
        private Route route;
        private RuntimeException failure;

        private Playback(HapticPattern pattern, Priority priority, Mode mode, int count, int spacing) {
            this.mode = mode;
            this.priority = Objects.requireNonNull(priority);
            this.pattern = Objects.requireNonNull(pattern);
            this.remaining = count;
            this.spacing = spacing;
        }
        public Status status() {
            return status;
        }
        public long submissions() {
            return count;
        }
        /** Null before the first successful call. Only ENVELOPE preserves continuous sharpness. */
        public Route route() {
            return route;
        }
        public RuntimeException failure() {
            return failure;
        }
        /** Milliseconds since the first software submission. Null if nothing was submitted. */
        public Long lastSubmittedMs() {
            return count == 0 ? null : last - first;
        }
        /** Greatest submission delay relative to the scheduled time. Excludes initial engine startup. */
        public Long maxLatenessMs() {
            return count == 0 ? null : maxLateness;
        }
        public Long lastTargetMs() {
            return count == 0 ? null : planned - first;
        }
    }

    interface Driver {
        void checkThread();
        Capabilities capabilities();
        Route submit(HapticPattern pattern);
        void cancel();
        long now();
        void schedule(long at, Runnable action);
        void unschedule();
    }
    private final Driver driver;
    private boolean active = true, closed;
    private Playback current;
    private long revision;

    public HapticPlayer(Context context) {
        this(new AndroidDriver(context));
    }
    HapticPlayer(Driver driver) {
        this.driver = driver;
        driver.checkThread();
    }
    public Capabilities capabilities() {
        driver.checkThread();
        return driver.capabilities();
    }
    /** Resolve device-specific commands without touching the actuator. */
    public HapticPlan plan(HapticPattern pattern) {
        return new HapticPlan(pattern, capabilities());
    }
    public Playback current() {
        driver.checkThread();
        return current;
    }

    public Playback play(HapticPattern pattern) {
        return play(pattern, 1, 0, Priority.NORMAL);
    }

    /** Count includes the first pass. Gap follows the last event of each nonfinal pass. */
    public Playback play(HapticPattern pattern, int count, int gapMs, Priority priority) {
        require(count >= 1 && count <= 100, "count");
        require(gapMs >= 0 && gapMs <= 10000, "gapMs");
        return begin(new Playback(pattern, priority, Mode.FINITE, count, gapMs));
    }
    /** Submit the first pulse immediately. The rhythm lasts until stopped or interrupted. */
    public Playback startRhythm(Rhythm rhythm, Priority priority) {
        return begin(new Playback(rhythm.pulse, priority, Mode.RHYTHM, 0, rhythm.intervalMs));
    }

    /** Submit one pattern per cycle. Call stop or deactivate the player to end an indefinite loop. */
    public Playback startLoop(HapticPattern pattern, int gapMs, Priority priority) {
        checkLoop(pattern, gapMs);
        return begin(new Playback(pattern, priority, Mode.LOOP, 0, gapMs));
    }
    private static void checkLoop(HapticPattern pattern, int gapMs) {
        require(gapMs >= 0 && gapMs <= 10000, "gapMs");
        require(pattern.durationMs + gapMs >= 20, "intervalMs");
    }

    /** Only the next cycle changes. The current cycle is never truncated by an edit. */
    public void updateLoop(Playback owner, HapticPattern pattern, int gapMs) {
        driver.checkThread();
        if (owner == null || owner != current || owner.mode != Mode.LOOP || owner.status != Status.RUNNING)
            throw new Rejected(Rejection.NOT_CURRENT_LOOP);
        checkLoop(pattern, gapMs);
        owner.pattern = pattern;
        owner.spacing = gapMs;
        arm(owner, owner.roundEnd + Math.max(gapMs, 20 - owner.lastWidth));
    }

    private Playback begin(Playback next) {
        driver.checkThread();
        if (closed)
            throw new Rejected(Rejection.CLOSED);
        if (!active)
            throw new Rejected(Rejection.INACTIVE);
        if (!driver.capabilities().available)
            throw new Rejected(Rejection.UNSUPPORTED);
        if (current != null) {
            if (current.priority.ordinal() > next.priority.ordinal())
                throw new Rejected(Rejection.BUSY);
            Playback old = current;
            finish(Status.REPLACED, true);
            if (old.failure != null)
                throw old.failure;
        }
        current = next;
        send(next, next.pattern, driver.now(), false);
        return next;
    }

    /** Retime the next beat from the previous submission. Never emits a pulse inline. */
    public void update(Playback owner, Rhythm rhythm) {
        driver.checkThread();
        if (owner == null || owner != current || owner.mode != Mode.RHYTHM
            || owner.status != Status.RUNNING)
            throw new Rejected(Rejection.NOT_CURRENT_RHYTHM);
        if (owner.spacing == rhythm.intervalMs && owner.pattern.durationMs == rhythm.pulse.durationMs) {
            HapticPattern.Event currentPulse = owner.pattern.events.get(0),
                                nextPulse = rhythm.pulse.events.get(0);
            if (currentPulse.sharpness == nextPulse.sharpness
                && currentPulse.points.get(0).intensity == nextPulse.points.get(0).intensity)
                return;
        }
        owner.pattern = rhythm.pulse;
        if (owner.spacing != rhythm.intervalMs) {
            owner.spacing = rhythm.intervalMs;
            long origin = owner.roundEnd - owner.lastWidth;
            arm(owner, Math.max(owner.roundEnd + 1, origin + owner.spacing));
        }
    }

    private void send(Playback p, HapticPattern pattern, long target, boolean resuming) {
        try {
            Route selected = driver.submit(pattern);
            p.last = driver.now();
            if (p.count++ == 0) {
                p.first = p.last;
                target = p.first;
            }
            p.planned = target;
            p.route = selected;
            p.maxLateness = Math.max(p.maxLateness, p.last - target);
            p.inFlight = pattern;
            if (resuming) {
                restoreDeadline(p, p.last);
                return;
            }
            if (p.remaining > 0)
                p.remaining--;
            p.roundEnd = p.last + pattern.durationMs;
            p.lastWidth = pattern.durationMs;
            if (p.mode == Mode.RHYTHM) {
                arm(p, PlaybackTimeline.nextBeat(p.planned, p.last, p.spacing, pattern.durationMs));
            } else
                arm(p, p.roundEnd + (finalRound(p) ? 0 : p.spacing));
        } catch (RuntimeException error) {
            fail(p, error);
        }
    }
    private boolean finalRound(Playback p) {
        return p.mode == Mode.FINITE && p.remaining == 0;
    }
    private void fail(Playback p, RuntimeException error) {
        p.failure = error;
        finish(Status.FAILED, true);
    }

    private void arm(Playback p, long target) {
        if (p.scheduled && p.due == target)
            return;
        if (p.scheduled && p.due <= driver.now() && target <= driver.now()) {
            p.due = target;
            return;
        }
        long token = ++revision;
        driver.unschedule();
        p.due = target;
        p.scheduled = true;
        try {
            driver.schedule(target, () -> {
                if (current != p || revision != token || p.status != Status.RUNNING)
                    return;
                p.scheduled = false;
                if (driver.now() < p.due)
                    arm(p, p.due);
                else if (finalRound(p))
                    finish(Status.TIMELINE_ENDED, false);
                else
                    send(p, p.pattern, p.due, false);
            });
        } catch (RuntimeException error) {
            fail(p, error);
        }
    }

    /** Freeze the active timeline, including a pending gap. Paused ownership still honors priority. */
    public void pause(Playback owner) {
        driver.checkThread();
        if (owner == null || current != owner || owner.status != Status.RUNNING)
            return;
        long now = driver.now();
        if (finalRound(owner) && now >= owner.due) {
            finish(Status.TIMELINE_ENDED, false);
            return;
        }
        ++revision;
        driver.unschedule();
        owner.scheduled = false;
        owner.pausedAt = now;
        owner.tail = PlaybackTimeline.tail(owner.inFlight, now - owner.last);
        owner.status = Status.PAUSED;
        try {
            driver.cancel();
        } catch (RuntimeException error) {
            owner.failure = error;
            finish(Status.FAILED, false);
        }
    }

    /** A stale or already-running handle cannot restart output. */
    public void resume(Playback owner) {
        driver.checkThread();
        if (owner == null || current != owner || owner.status != Status.PAUSED)
            return;
        owner.status = Status.RUNNING;
        HapticPattern rest = owner.tail;
        owner.tail = null;
        owner.inFlight = null;
        if (rest != null)
            send(owner, rest, driver.now(), true);
        else
            restoreDeadline(owner, driver.now());
    }
    private void restoreDeadline(Playback p, long now) {
        p.roundEnd += now - p.pausedAt;
        arm(p, now + Math.max(0, p.due - p.pausedAt));
    }

    public void stop(Playback owner) {
        driver.checkThread();
        if (owner != null && current == owner)
            finish(Status.STOPPED, true);
    }
    private void finish(Status status, boolean cancel) {
        Playback p = current;
        if (p == null)
            return;
        current = null;
        ++revision;
        driver.unschedule();
        cancel = cancel && p.status != Status.PAUSED;
        p.inFlight = null;
        p.tail = null;
        p.status = status;
        if (cancel) {
            try {
                driver.cancel();
            } catch (RuntimeException error) {
                if (p.failure == null)
                    p.failure = error;
                else if (p.failure != error)
                    p.failure.addSuppressed(error);
                p.status = Status.FAILED;
            }
        }
    }
    /** Deactivation discards pending playback. Reactivation never replays an old effect. */
    public void setActive(boolean value) {
        driver.checkThread();
        active = value;
        if (!value)
            finish(Status.INACTIVE, true);
    }
    @Override
    public void close() {
        driver.checkThread();
        closed = true;
        finish(Status.CLOSED, true);
    }
}
