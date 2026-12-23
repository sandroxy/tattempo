package com.sandrox.tattempo.bridge;

import android.app.*;
import android.os.*;
import com.sandrox.tattempo.HapticPlayer;
import java.lang.ref.WeakReference;
import org.json.*;

/** Asynchronous across runtimes. All validation and playback stay on the same main queue. */
public final class TattempoBinding implements Application.ActivityLifecycleCallbacks {
    private final Handler main = new Handler(Looper.getMainLooper());
    private Commands channel;
    private WeakReference<Activity> owner = new WeakReference<>(null);
    private Application app;
    private boolean invalidated;
    private static final TattempoBinding uni = new TattempoBinding();
    public static TattempoBinding shared() {
        return uni;
    }

    public void request(Activity activity, String input, Reply reply) {
        main.post(() -> reply.complete(dispatch(activity, input)));
    }
    String dispatch(Activity activity, String input) {
        try {
            if (invalidated)
                return Commands.error("closed", "Runtime disposed").toString();
            if (input == null || input.length() > 320 * 1024)
                throw new IllegalArgumentException("size");
            JSONObject data = new JSONObject(input);
            String op = Commands.text(data, "op");
            if (op.equals("open")) {
                if (activity == null || activity.isFinishing() || activity.isDestroyed())
                    return Commands.error("inactive", "No foreground activity").toString();
                Commands next = new Commands(new HapticPlayer(activity.getApplicationContext()));
                release();
                app = activity.getApplication();
                app.registerActivityLifecycleCallbacks(this);
                owner = new WeakReference<>(activity);
                channel = next;
            }
            if (channel == null)
                return Commands.error("stale", "No live session").toString();
            JSONObject result = channel.execute(op, data);
            if (op.equals("close") && channel.owns(data))
                release();
            if (!result.has("code"))
                result.put("code", "ok");
            return result.toString();
        } catch (HapticPlayer.Rejected ex) {
            return Commands.error(Commands.camel(ex.reason), ex.toString()).toString();
        } catch (JSONException | IllegalArgumentException ex) {
            return Commands.error("invalid", ex.toString()).toString();
        } catch (RuntimeException ex) {
            return Commands.error("native", ex.toString()).toString();
        }
    }
    private void release() {
        if (channel != null)
            channel.close();
        channel = null;
        owner.clear();
        if (app != null)
            app.unregisterActivityLifecycleCallbacks(this);
        app = null;
    }
    public void invalidate() {
        main.post(() -> {
            invalidated = true;
            release();
        });
    }
    @Override
    public void onActivityPaused(Activity a) {
        if (a == owner.get())
            channel.active(false);
    }
    @Override
    public void onActivityResumed(Activity a) {
        if (a == owner.get())
            channel.active(true);
    }
    @Override
    public void onActivityDestroyed(Activity a) {
        if (a == owner.get())
            release();
    }
    @Override
    public void onActivityStarted(Activity a) {}
    @Override
    public void onActivityStopped(Activity a) {}
    @Override
    public void onActivityCreated(Activity a, Bundle state) {}
    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle state) {}
}
