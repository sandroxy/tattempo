package com.sandrox.tattempo;

import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPlayer.Route;
import java.util.*;

/** Device-specific software commands before submission. No prediction of perceived equivalence. */
public final class HapticPlan {
    public enum Loss {
        PULSE_AS_WAVEFORM,
        SHARPNESS_IGNORED,
        SHARPNESS_DISCRETE,
        INTENSITY_BINARY,
        INTENSITY_QUANTIZED,
        CURVE_SAMPLED,
        BOUNDARIES_MERGED
    }
    public final Route route;
    public final Set<Loss> losses;
    final RenderPlan.Wave wave;
    final RenderPlan.Envelope envelope;
    final List<Primitive> primitives;

    static final class Primitive {
        final int delay;
        final boolean tick;
        final float scale;
        Primitive(Event event, int previousEnd) {
            delay = event.startMs - previousEnd;
            tick = event.sharpness >= .5;
            scale = (float) event.points.get(0).intensity;
        }
    }

    HapticPlan(HapticPattern pattern, Capabilities device) {
        if (!device.available)
            throw new HapticPlayer.Rejected(HapticPlayer.Rejection.UNSUPPORTED);
        EnumSet<Loss> flags = EnumSet.noneOf(Loss.class);
        envelope = RenderPlan.envelope(pattern, device.envelope);
        if (envelope != null) {
            route = Route.ENVELOPE;
            wave = null;
            primitives = Collections.emptyList();
        } else if (RenderPlan.canCompose(pattern, device)) {
            route = Route.PRIMITIVES;
            flags.add(Loss.SHARPNESS_DISCRETE);
            wave = null;
            ArrayList<Primitive> list = new ArrayList<>();
            int end = 0;
            for (Event e : pattern.events) {
                list.add(new Primitive(e, end));
                end = e.startMs + RenderPlan.primitiveDuration(e, device);
            }
            primitives = Collections.unmodifiableList(list);
        } else {
            route = device.amplitude ? Route.AMPLITUDE : Route.ON_OFF;
            wave = new RenderPlan.Wave(pattern, device.amplitude);
            primitives = Collections.emptyList();
            flags.add(Loss.SHARPNESS_IGNORED);
            flags.add(device.amplitude ? Loss.INTENSITY_QUANTIZED : Loss.INTENSITY_BINARY);
            for (Event e : pattern.events) {
                if (e.isPulse())
                    flags.add(Loss.PULSE_AS_WAVEFORM);
                else
                    flags.add(Loss.CURVE_SAMPLED);
            }
            if (wave.merged)
                flags.add(Loss.BOUNDARIES_MERGED);
        }
        losses = Collections.unmodifiableSet(flags);
    }

    /** Equality of generated commands on the same device, independent of design labels and metadata. */
    public boolean sameCommandsAs(HapticPlan other) {
        if (route != other.route)
            return false;
        if (wave != null)
            return Arrays.equals(wave.timings(), other.wave.timings())
                && Arrays.equals(wave.amplitudes(), other.wave.amplitudes());
        if (envelope != null)
            return envelope.sameCommandsAs(other.envelope);
        if (primitives.size() != other.primitives.size())
            return false;
        for (int i = 0; i < primitives.size(); i++) {
            Primitive a = primitives.get(i), b = other.primitives.get(i);
            if (a.tick != b.tick || a.delay != b.delay || a.scale != b.scale)
                return false;
        }
        return true;
    }
}
