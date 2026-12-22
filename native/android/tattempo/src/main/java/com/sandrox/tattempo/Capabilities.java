package com.sandrox.tattempo;

/** Physical vibrator and features usable by this player. Null hardware limits were not reported. */
public final class Capabilities {
    public final boolean available, amplitude;
    public final Integer clickMs, tickMs;
    public final EnvelopeLimits envelope;

    public static final class EnvelopeLimits {
        public final int maxPoints;
        public final long minStepMs, maxStepMs, maxDurationMs;
        EnvelopeLimits(int maxPoints, long minStepMs, long maxStepMs, long maxDurationMs) {
            this.maxPoints = maxPoints;
            this.minStepMs = minStepMs;
            this.maxStepMs = maxStepMs;
            this.maxDurationMs = maxDurationMs;
        }
    }
    Capabilities(
        boolean available, boolean amplitude, Integer clickMs, Integer tickMs, EnvelopeLimits envelope) {
        this.available = available;
        this.amplitude = amplitude;
        this.clickMs = clickMs;
        this.tickMs = tickMs;
        this.envelope = envelope;
    }
}
