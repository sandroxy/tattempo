package com.sandrox.tattempo;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import androidx.annotation.RequiresApi;
import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import com.sandrox.tattempo.HapticPlayer.Route;

final class AndroidDriver implements HapticPlayer.Driver {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Vibrator vibrator;
    private final Capabilities device;
    AndroidDriver(Context context) {
        checkThread();
        vibrator = Build.VERSION.SDK_INT >= 31 ? Api31.vibrator(context)
                                               : context.getSystemService(Vibrator.class);
        boolean available = vibrator != null && vibrator.hasVibrator();
        int[] durations = available && Build.VERSION.SDK_INT >= 31 ? Api31.durations(vibrator) : null;
        device = new Capabilities(available, available && vibrator.hasAmplitudeControl(),
            durations == null || durations[0] <= 0 ? null : durations[0],
            durations == null || durations[1] <= 0 ? null : durations[1],
            available && Build.VERSION.SDK_INT >= 36 ? Api36.limits(vibrator) : null);
    }
    public void checkThread() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("mainThread");
    }
    public Capabilities capabilities() {
        return device;
    }
    public long now() {
        return SystemClock.uptimeMillis();
    }
    public void schedule(long at, Runnable action) {
        if (!handler.postAtTime(action, at))
            throw new IllegalStateException("looperExiting");
    }
    public void unschedule() {
        handler.removeCallbacksAndMessages(null);
    }
    public void cancel() {
        vibrator.cancel();
    }

    public Route submit(HapticPattern pattern) {
        Route route = RenderPlan.select(pattern, device);
        VibrationEffect effect;
        if (route == Route.ENVELOPE && Build.VERSION.SDK_INT >= 36)
            effect = Api36.envelope(pattern.events.get(0));
        else if (route == Route.PRIMITIVES && Build.VERSION.SDK_INT >= 31)
            effect = Api31.compose(pattern, device);
        else {
            RenderPlan.Wave wave = new RenderPlan.Wave(pattern, device.amplitude);
            effect = VibrationEffect.createWaveform(wave.timings(), wave.amplitudes(), -1);
        }
        // Keep foreground feedback in one usage category across every rendering path.
        if (Build.VERSION.SDK_INT >= 33)
            Api33.vibrate(vibrator, effect);
        else
            vibrateLegacy(effect);
        return route;
    }

    @SuppressWarnings("deprecation")
    private void vibrateLegacy(VibrationEffect effect) {
        vibrator.vibrate(effect,
            new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
    }

    @RequiresApi(33)
    private static final class Api33 {
        static void vibrate(Vibrator vibrator, VibrationEffect effect) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
        }
    }

    @RequiresApi(31)
    private static final class Api31 {
        static Vibrator vibrator(Context context) {
            VibratorManager manager = context.getSystemService(VibratorManager.class);
            return manager == null ? null : manager.getDefaultVibrator();
        }
        static int[] durations(Vibrator vibrator) {
            return vibrator.getPrimitiveDurations(
                VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK);
        }
        static VibrationEffect compose(HapticPattern pattern, Capabilities device) {
            VibrationEffect.Composition composition = VibrationEffect.startComposition();
            int end = 0;
            for (Event event : pattern.events) {
                int id = event.sharpness >= .5 ? VibrationEffect.Composition.PRIMITIVE_TICK
                                               : VibrationEffect.Composition.PRIMITIVE_CLICK;
                composition.addPrimitive(id, (float) event.points.get(0).intensity, event.startMs - end);
                end = event.startMs + RenderPlan.primitiveDuration(event, device);
            }
            return composition.compose();
        }
    }
    @RequiresApi(36)
    private static final class Api36 {
        static Capabilities.EnvelopeLimits limits(Vibrator vibrator) {
            if (!vibrator.areEnvelopeEffectsSupported())
                return null;
            android.os.vibrator.VibratorEnvelopeEffectInfo info = vibrator.getEnvelopeEffectInfo();
            return new Capabilities.EnvelopeLimits(info.getMaxSize(),
                info.getMinControlPointDurationMillis(), info.getMaxControlPointDurationMillis(),
                info.getMaxDurationMillis());
        }
        static VibrationEffect envelope(Event event) {
            VibrationEffect.BasicEnvelopeBuilder builder =
                new VibrationEffect.BasicEnvelopeBuilder().setInitialSharpness((float) event.sharpness);
            int at = 0;
            for (int i = 1; i < event.points.size(); i++) {
                Point point = event.points.get(i);
                builder.addControlPoint(
                    (float) point.intensity, (float) event.sharpness, point.timeMs - at);
                at = point.timeMs;
            }
            return builder.build();
        }
    }
}
