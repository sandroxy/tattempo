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
    public enum Status { RUNNING, TIMELINE_ENDED, STOPPED, REPLACED, INACTIVE, FAILED, CLOSED }
    public enum Route { PRIMITIVES, ENVELOPE, AMPLITUDE, ON_OFF }
    public enum Rejection { CLOSED, INACTIVE, BUSY, UNSUPPORTED, NOT_CURRENT_RHYTHM }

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
            require(intervalMs >= 60 && intervalMs <= 3000, "intervalMs");
            this.intervalMs = intervalMs;
            pulse = new HapticPattern(HapticPattern.Event.pulse(0, intensity, sharpness));
        }
    }

    /** Identity is used to reject stale updates and make stop safe after a replacement. */
    public static final class Playback {
        public final Priority priority;
        private Status status = Status.RUNNING;
        private HapticPattern pattern;
        private int remaining, spacing;
        private long count, first, last, planned;
        private Route route;
        private RuntimeException failure;

        private Playback(HapticPattern pattern, Priority priority, int count, int spacing) {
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
        return begin(new Playback(pattern, priority, count, pattern.durationMs + gapMs));
    }
    /** Submit the first pulse immediately. The rhythm lasts until stopped or interrupted. */
    public Playback startRhythm(Rhythm rhythm, Priority priority) {
        return begin(new Playback(rhythm.pulse, priority, -1, rhythm.intervalMs));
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
        send(next, driver.now());
        return next;
    }

    /** Change the next pulse relative to the last submission. No pulse is emitted inline. */
    public void update(Playback owner, Rhythm rhythm) {
        driver.checkThread();
        if (owner == null || current != owner || owner.remaining != -1)
            throw new Rejected(Rejection.NOT_CURRENT_RHYTHM);
        owner.pattern = rhythm.pulse;
        if (owner.spacing != rhythm.intervalMs) {
            owner.spacing = rhythm.intervalMs;
            try {
                arm(owner);
            } catch (RuntimeException error) {
                owner.failure = error;
                finish(Status.FAILED, true);
            }
        }
    }
    private void send(Playback p, long target) {
        try {
            Route selected = driver.submit(p.pattern);
            p.last = driver.now();
            if (p.count++ == 0) {
                p.first = p.last;
                target = p.first;
            }
            p.planned = target;
            p.route = selected;
            if (p.remaining > 0)
                p.remaining--;
            arm(p);
        } catch (RuntimeException error) {
            p.failure = error;
            finish(Status.FAILED, true);
        }
    }

    private void arm(Playback p) {
        long token = ++revision;
        driver.unschedule();
        long target = p.last + (p.remaining == 0 ? p.pattern.durationMs : p.spacing);
        driver.schedule(target, () -> {
            if (current != p || revision != token)
                return;
            if (p.remaining == 0)
                finish(Status.TIMELINE_ENDED, false);
            else
                send(p, target);
        });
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
