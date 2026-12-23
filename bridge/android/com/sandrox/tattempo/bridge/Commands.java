package com.sandrox.tattempo.bridge;

import com.sandrox.tattempo.*;
import com.sandrox.tattempo.HapticPlayer.*;
import java.util.*;
import org.json.*;

/** One main-thread channel. Only its two most recent receipts are retained. */
final class Commands {
    private final HapticPlayer player;
    private final String session = UUID.randomUUID().toString();
    private Playback last, previous;
    private int serial;
    private boolean closed;

    Commands(HapticPlayer player) {
        this.player = player;
    }

    static String camel(Enum<?> value) {
        StringBuilder out = new StringBuilder();
        boolean upper = false;
        for (char ch : value.name().toCharArray()) {
            if (ch == '_') {
                upper = true;
                continue;
            }
            out.append(upper ? ch : Character.toLowerCase(ch));
            upper = false;
        }
        return out.toString();
    }
    private static Object nullable(Object value) {
        return value == null ? JSONObject.NULL : value;
    }
    static JSONObject error(String code, String message) {
        try {
            return new JSONObject().put("code", code).put("message", message);
        } catch (JSONException impossible) {
            throw new AssertionError(impossible);
        }
    }
    static String text(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof String))
            throw new IllegalArgumentException(key);
        return (String) value;
    }
    private static double number(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof Number) || !Double.isFinite(((Number) value).doubleValue()))
            throw new IllegalArgumentException(key);
        return ((Number) value).doubleValue();
    }
    private static int integer(JSONObject data, String key) throws JSONException {
        double value = number(data, key);
        if (value != (int) value)
            throw new IllegalArgumentException(key);
        return (int) value;
    }
    private static Rhythm rhythm(JSONObject q) throws JSONException {
        int interval = integer(q, "intervalMs");
        double level = number(q, "intensity"), edge = number(q, "sharpness");
        return q.has("widthMs") ? new Rhythm(interval, level, edge, integer(q, "widthMs"))
                                : new Rhythm(interval, level, edge);
    }
    private static Priority priority(JSONObject q) throws JSONException {
        if (!q.has("priority"))
            return Priority.NORMAL;
        switch (text(q, "priority")) {
            case "important":
                return Priority.IMPORTANT;
            case "normal":
                return Priority.NORMAL;
            default:
                throw new IllegalArgumentException("priority");
        }
    }
    private static HapticPattern pattern(JSONObject q) throws JSONException {
        return PatternJSON.decode(text(q, "document"));
    }
    private static JSONObject describe(HapticPattern p) throws JSONException {
        return new JSONObject()
            .put("document", PatternJSON.encode(p))
            .put("durationMs", p.durationMs)
            .put("eventCount", p.events.size());
    }
    private JSONObject receipt(Playback p, int id) throws JSONException {
        JSONObject reply = new JSONObject()
                               .put("id", String.valueOf(id))
                               .put("status", camel(p.status()))
                               .put("priority", camel(p.priority))
                               .put("submissions", p.submissions())
                               .put("route", p.route() == null ? JSONObject.NULL : camel(p.route()))
                               .put("lastTargetMs", nullable(p.lastTargetMs()))
                               .put("lastSubmittedMs", nullable(p.lastSubmittedMs()))
                               .put("maxLatenessMs", nullable(p.maxLatenessMs()));
        if (p.failure() != null) {
            Throwable ex = p.failure();
            reply.put("failure", ex.toString());
            if (ex.getSuppressed().length > 0)
                reply.put("cancellationFailure", ex.getSuppressed()[0].toString());
        }
        return reply;
    }
    private JSONObject started(Playback p) throws JSONException {
        previous = last;
        last = p;
        return receipt(p, ++serial);
    }
    private JSONObject capabilities() throws JSONException {
        Capabilities c = player.capabilities();
        Capabilities.EnvelopeLimits e = c.envelope;
        return new JSONObject()
            .put("platform", "android")
            .put("available", c.available)
            .put("amplitude", c.amplitude)
            .put("clickMs", nullable(c.clickMs))
            .put("tickMs", nullable(c.tickMs))
            .put("envelope",
                e == null ? JSONObject.NULL
                          : new JSONObject()
                                .put("maxPoints", e.maxPoints)
                                .put("minStepMs", e.minStepMs)
                                .put("maxStepMs", e.maxStepMs)
                                .put("maxDurationMs", e.maxDurationMs));
    }
    void active(boolean value) {
        player.setActive(value);
    }
    void close() {
        closed = true;
        player.close();
    }
    boolean owns(JSONObject q) {
        return session.equals(q.opt("session"));
    }

    JSONObject execute(String op, JSONObject q) throws JSONException {
        if (closed)
            return error("closed", "Session closed");
        if (!op.equals("open") && !owns(q))
            return error("stale", "Session replaced");
        switch (op) {
            case "open":
                return capabilities().put("session", session);
            case "capabilities":
                return capabilities();
            case "close":
                close();
                return last == null ? new JSONObject() : receipt(last, serial);
            case "preset":
                String name = text(q, "name");
                for (Preset item : Preset.values())
                    if (camel(item).equals(name))
                        return describe(item.pattern);
                throw new IllegalArgumentException("name");
            case "pulseTrain":
                return describe(HapticPattern.pulseTrain(integer(q, "count"), integer(q, "intervalMs"),
                    integer(q, "widthMs"), number(q, "intensity"), number(q, "sharpness")));
            case "inspect":
                return describe(pattern(q).scaled(
                    q.has("speed") ? number(q, "speed") : 1, q.has("gain") ? number(q, "gain") : 1));
            case "plan":
                HapticPlan plan = player.plan(pattern(q));
                JSONArray losses = new JSONArray();
                for (HapticPlan.Loss loss : plan.losses) losses.put(camel(loss));
                return new JSONObject().put("route", camel(plan.route)).put("losses", losses);
            case "compare":
                return new JSONObject().put("same",
                    player.plan(pattern(q))
                        .sameCommandsAs(player.plan(PatternJSON.decode(text(q, "other")))));
            case "play":
                return started(player.play(pattern(q), q.has("count") ? integer(q, "count") : 1,
                    q.has("gapMs") ? integer(q, "gapMs") : 0, priority(q)));
            case "startRhythm":
                return started(player.startRhythm(rhythm(q), priority(q)));
            case "startLoop":
                return started(
                    player.startLoop(pattern(q), q.has("gapMs") ? integer(q, "gapMs") : 0, priority(q)));
            case "status":
            case "stop":
            case "pause":
            case "resume":
            case "update":
            case "updateLoop":
                break;
            default:
                throw new IllegalArgumentException("op");
        }
        String id = text(q, "id");
        if (op.equals("status") && previous != null && id.equals(String.valueOf(serial - 1)))
            return receipt(previous, serial - 1);
        if (last == null || !id.equals(String.valueOf(serial)))
            return error("stale", "Playback replaced");
        switch (op) {
            case "pause":
                player.pause(last);
                break;
            case "resume":
                player.resume(last);
                break;
            case "stop":
                player.stop(last);
                break;
            case "update":
                player.update(last, rhythm(q));
                break;
            case "updateLoop":
                player.updateLoop(last, pattern(q), q.has("gapMs") ? integer(q, "gapMs") : 0);
                break;
            default:
                break;
        }
        return receipt(last, serial);
    }
}
