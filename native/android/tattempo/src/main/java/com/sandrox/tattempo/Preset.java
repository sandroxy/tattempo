package com.sandrox.tattempo;

import static com.sandrox.tattempo.HapticPattern.Event.*;

import com.sandrox.tattempo.HapticPattern.Point;

/** Ready-to-play patterns. Presets carry no application-specific meaning. */
public enum Preset {
    TAP(pulse(0, .8, .85)),
    DOUBLE_TAP(pulse(0, .8, .85), pulse(145, .8, .85)),
    HEARTBEAT(pulse(0, 1, .25), pulse(160, .55, .25), pulse(760, 1, .25), pulse(920, .55, .25)),
    RISE(continuous(0, .55, new Point(0, 0), new Point(460, 1), new Point(500, 0))),
    FALL(continuous(0, .55, new Point(0, 0), new Point(40, 1), new Point(500, 0))),
    SWELL(continuous(0, .3, new Point(0, 0), new Point(350, .95), new Point(700, 0))),
    ACCELERATE(
        pulse(0, .5, .55), pulse(360, .6, .6), pulse(600, .7, .7), pulse(760, .8, .8), pulse(860, 1, .9)),
    ECHO(continuous(0, .4, new Point(0, 0), new Point(40, .95), new Point(230, 0)), pulse(355, .75, .8),
        pulse(515, .35, .6)),
    // Each impact loses energy and spends less time in flight.
    BOUNCE(pulse(0, 1, .38), pulse(300, .83, .38), pulse(510, .68, .38), pulse(660, .54, .38),
        pulse(765, .41, .38), pulse(840, .3, .38)),
    // Preserve a silent gap before the release even on on/off actuators.
    CHARGE(continuous(0, .3, new Point(0, 0), new Point(400, .82), new Point(430, 0)),
        pulse(540, 1, .95)),
    DECELERATE(pulse(0, .8, .6), pulse(100, .8, .6), pulse(260, .8, .6), pulse(500, .8, .6),
        pulse(860, .8, .6)),
    ACCENT(pulse(0, .65, .8), pulse(125, .65, .8),
        continuous(280, .45, new Point(0, 0), new Point(20, .9), new Point(240, .9), new Point(260, 0))),
    FLUTTER(HapticPattern.pulseTrain(7, 48, 12, .62, .6)),
    SUSTAIN(continuous(0, .55, new Point(0, 0), new Point(20, .72), new Point(480, .72),
        new Point(500, 0)));

    public final HapticPattern pattern;
    Preset(HapticPattern.Event... events) {
        this(new HapticPattern(events));
    }
    Preset(HapticPattern pattern) {
        this.pattern = pattern;
    }
}
