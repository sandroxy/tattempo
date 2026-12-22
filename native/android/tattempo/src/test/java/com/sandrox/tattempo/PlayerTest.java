package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPlayer.Priority.*;
import static org.junit.Assert.*;

import com.sandrox.tattempo.HapticPlayer.*;
import org.junit.Test;

public class PlayerTest {
    private final Clock clock = new Clock();
    private final HapticPlayer player = new HapticPlayer(clock);
    private static final HapticPattern tap = Preset.TAP.pattern;
    private static class Clock implements HapticPlayer.Driver {
        long time, due;
        int stops;
        Runnable tick;
        RuntimeException error, stopError, scheduleError;
        boolean available = true;
        HapticPattern pattern;
        public void checkThread() {}
        public Capabilities capabilities() {
            return new Capabilities(available, true, null, null, null);
        }
        public Route submit(HapticPattern p) {
            if (error != null)
                throw error;
            pattern = p;
            return Route.AMPLITUDE;
        }
        public void cancel() {
            stops++;
            if (stopError != null)
                throw stopError;
        }
        public long now() {
            return time;
        }
        public void schedule(long at, Runnable job) {
            if (scheduleError != null)
                throw scheduleError;
            tick = job;
            due = at;
        }
        public void unschedule() {
            tick = null;
        }
        void advance(long by) {
            time += by;
            if (tick != null && due <= time)
                tick.run();
        }
    }

    @Test
    public void finitePatternHasNoTrailingGap() {
        Playback p = player.play(tap, 2, 80, NORMAL);
        clock.advance(99);
        assertEquals(1, p.submissions());
        clock.advance(1);
        assertEquals(2, p.submissions());
        clock.advance(20);
        assertEquals(Status.TIMELINE_ENDED, p.status());
        assertNull(player.current());
        assertNull(clock.tick);
    }

    @Test
    public void rapidChangesKeepPhaseAndDiscardLateWork() {
        Playback p = player.startRhythm(new Rhythm(600, .2, 1), NORMAL);
        Runnable stale = clock.tick;
        for (int i = 0; i < 10000; i++) player.update(p, new Rhythm(100 + i % 2, .7, .5));
        stale.run();
        clock.advance(100);
        assertEquals(1, p.submissions());
        clock.advance(51);
        assertEquals(2, p.submissions());
        assertEquals(.7, clock.pattern.events.get(0).intensityAt(0), 0);
        assertEquals(Long.valueOf(101), p.lastTargetMs());
        assertEquals(Long.valueOf(151), p.lastSubmittedMs());
        clock.advance(5000);
        assertEquals(3, p.submissions());
        assertEquals(5252, clock.due);
        stale = clock.tick;
        player.stop(p);
        player.stop(p);
        stale.run();
        assertEquals(1, clock.stops);
        assertNull(clock.tick);
    }

    @Test
    public void replacementAndLifecycle() {
        Playback first = player.play(tap);
        Runnable stale = clock.tick;
        Playback important = player.play(tap, 1, 0, IMPORTANT);
        assertEquals(Status.REPLACED, first.status());
        assertEquals(Rejection.BUSY, assertThrows(Rejected.class, () -> player.play(tap)).reason);
        player.stop(first);
        stale.run();
        assertSame(important, player.current());
        player.setActive(false);
        assertEquals(Status.INACTIVE, important.status());
        assertEquals(Rejection.INACTIVE, assertThrows(Rejected.class, () -> player.play(tap)).reason);
        player.setActive(true);
        assertNull(player.current());
        Playback last = player.play(tap);
        player.close();
        player.close();
        assertEquals(Status.CLOSED, last.status());
        assertEquals(Rejection.CLOSED, assertThrows(Rejected.class, () -> player.play(tap)).reason);
    }
    @Test
    public void noSuccessOnFailure() {
        clock.available = false;
        assertEquals(Rejection.UNSUPPORTED, assertThrows(Rejected.class, () -> player.play(tap)).reason);
        clock.available = true;
        clock.error = new SecurityException("denied");
        clock.stopError = new IllegalStateException("cancel");
        Playback p = player.play(tap);
        assertSame(clock.error, p.failure());
        assertSame(clock.stopError, p.failure().getSuppressed()[0]);
        assertNull(p.route());
        assertNull(p.lastSubmittedMs());
        assertEquals(Status.FAILED, p.status());
        assertNull(clock.tick);
    }

    @Test
    public void lostScheduleCannotLeaveAnOrphanedRhythm() {
        Playback p = player.startRhythm(new Rhythm(230, .5, 1), NORMAL);
        Runnable stale = clock.tick;
        clock.scheduleError = new IllegalStateException("exiting");
        player.update(p, new Rhythm(160, .8, .4));
        assertSame(clock.scheduleError, p.failure());
        assertEquals(Status.FAILED, p.status());
        assertNull(player.current());
        assertNull(clock.tick);
        stale.run();
        assertEquals(1, p.submissions());
        assertEquals(1, clock.stops);
    }

    @Test
    public void invalidRequestsDoNotPreempt() {
        Playback old = player.play(tap);
        assertThrows(IllegalArgumentException.class, () -> player.play(tap, 0, 0, NORMAL));
        assertThrows(IllegalArgumentException.class, () -> new Rhythm(19, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> new Rhythm(3001, .5, 1));
        assertEquals(Rejection.NOT_CURRENT_RHYTHM,
            assertThrows(Rejected.class, () -> player.update(old, new Rhythm(60, 1, 1))).reason);
        assertSame(old, player.current());
    }
    @Test
    public void loopingUpdatesOnlyTheNextCycleAndHonorsPriority() {
        Playback p = player.startLoop(Preset.SWELL.pattern, 50, IMPORTANT);
        player.updateLoop(p, Preset.ECHO.pattern, 20);
        assertSame(Preset.SWELL.pattern, clock.pattern);
        assertEquals(720, clock.due);
        clock.advance(720);
        assertSame(Preset.ECHO.pattern, clock.pattern);
        assertEquals(1275, clock.due);
        player.pause(p);
        assertEquals(Status.PAUSED, p.status());
        assertThrows(Rejected.class, () -> player.updateLoop(p, tap, 0));
        assertEquals(Rejection.BUSY, assertThrows(Rejected.class, () -> player.play(tap)).reason);
        player.setActive(false);
        player.setActive(true);
        player.resume(p);
        assertEquals(Status.INACTIVE, p.status());
        assertNull(clock.tick);
        assertEquals(1, clock.stops);
        assertThrows(IllegalArgumentException.class,
            () -> player.startLoop(new HapticPattern(HapticPattern.Event.pulse(0, 1, 1, 1)), 0, NORMAL));
    }

    @Test
    public void resumePreservesRemainingCurveSilenceAndCount() {
        HapticPattern sequence = new HapticPattern(HapticPattern.Event.pulse(0, 1, 1),
            HapticPattern.Event.continuous(
                50, .2, new HapticPattern.Point(0, 0), new HapticPattern.Point(100, 1, .8)),
            HapticPattern.Event.pulse(240, .7, .6));
        Playback p = player.play(sequence, 2, 40, NORMAL);
        Runnable stale = clock.tick;
        clock.advance(100);
        player.pause(p);
        clock.advance(900);
        stale.run();
        player.resume(p);
        player.resume(p);
        assertEquals(2, p.submissions());
        assertEquals(2, clock.pattern.events.size());
        assertEquals(.5, clock.pattern.events.get(0).intensityAt(0), 1e-9);
        assertEquals(.5, clock.pattern.events.get(0).sharpnessAt(0), 1e-9);
        assertEquals(140, clock.pattern.events.get(1).startMs);
        assertEquals(1200, clock.due);
        clock.advance(170);
        player.pause(p);
        clock.advance(20);
        player.resume(p);
        assertEquals(2, p.submissions());
        assertEquals(1220, clock.due);
        clock.advance(30);
        assertSame(sequence, clock.pattern);
        clock.advance(260);
        assertEquals(Status.TIMELINE_ENDED, p.status());
        assertEquals(3, p.submissions());
    }

    @Test
    public void lateClockAndOneHourOfHighFrequencyTicks() {
        Playback p = player.startRhythm(new Rhythm(20, .7, .2), NORMAL);
        for (int i = 1; i <= 180000; i++) {
            clock.advance(clock.due - clock.time + i % 4);
            assertEquals(i + 1, p.submissions());
            assertEquals((i + 1) * 20L, clock.due);
        }
        assertEquals(Long.valueOf(3), p.maxLatenessMs());
        clock.advance(1200);
        assertEquals(180002, p.submissions());
        assertEquals(clock.time + 20, clock.due);
        player.pause(p);
        clock.advance(5000);
        player.resume(p);
        assertEquals(180002, p.submissions());
        assertEquals(clock.time + 20, clock.due);
        player.stop(p);
        assertNull(clock.tick);
    }

    @Test
    public void failureWhilePausingNeverRestarts() {
        Playback p = player.startLoop(tap, 0, NORMAL);
        clock.stopError = new IllegalStateException("cancel");
        player.pause(p);
        player.resume(p);
        assertSame(clock.stopError, p.failure());
        assertEquals(Status.FAILED, p.status());
        assertNull(player.current());
        assertNull(clock.tick);
    }
}
