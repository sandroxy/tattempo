package com.sandrox.tattempo;

import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;
import com.sandrox.tattempo.HapticPattern.Event;
import com.sandrox.tattempo.HapticPattern.Point;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Portable UTF-8 effect documents. No platform commands or engine state are serialized. */
public final class PatternJSON {
    private PatternJSON() {}
    public static final int VERSION = 1;
    private static final int LIMIT = 128 * 1024;

    /** Invalid documents throw IllegalArgumentException. I/O and syntax causes are preserved. */
    public static HapticPattern decode(String text) {
        check(text.length() <= LIMIT && text.getBytes(StandardCharsets.UTF_8).length <= LIMIT, "size");
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.beginObject();
            boolean version = false;
            ArrayList<Event> events = null;
            while (reader.hasNext()) {
                String key = reader.nextName();
                switch (key) {
                    case "version":
                        check(!version && integer(reader) == VERSION, "version");
                        version = true;
                        break;
                    case "events":
                        check(events == null, "events");
                        events = new ArrayList<>();
                        reader.beginArray();
                        while (reader.hasNext()) {
                            check(events.size() < HapticPattern.MAX_EVENTS, "eventCount");
                            events.add(event(reader));
                        }
                        reader.endArray();
                        break;
                    default:
                        throw new IllegalArgumentException("field: " + key);
                }
            }
            reader.endObject();
            check(version && events != null && reader.peek() == JsonToken.END_DOCUMENT, "document");
            return new HapticPattern(events.toArray(new Event[0]));
        } catch (IOException | IllegalStateException ex) {
            throw new IllegalArgumentException("document", ex);
        }
    }

    private static Event event(JsonReader reader) throws IOException {
        Integer start = null, width = null;
        Double sharpness = null, intensity = null;
        ArrayList<Point> points = null;
        Set<String> keys = new HashSet<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            check(keys.add(key), "duplicateField");
            switch (key) {
                case "startMs":
                    start = integer(reader);
                    break;
                case "sharpness":
                    sharpness = number(reader);
                    break;
                case "intensity":
                    intensity = number(reader);
                    break;
                case "widthMs":
                    width = integer(reader);
                    break;
                case "points":
                    reader.beginArray();
                    points = new ArrayList<>();
                    while (reader.hasNext()) {
                        check(points.size() < HapticPattern.MAX_POINTS, "pointCount");
                        reader.beginArray();
                        points.add(new Point(
                            integer(reader), number(reader), reader.hasNext() ? number(reader) : null));
                        reader.endArray();
                    }
                    reader.endArray();
                    break;
                default:
                    throw new IllegalArgumentException("field: " + key);
            }
        }
        reader.endObject();
        check(start != null && sharpness != null, "event");
        if (points != null) {
            check(width == null && intensity == null, "continuous");
            return Event.continuous(start, sharpness, points.toArray(new Point[0]));
        }
        check(width != null && intensity != null, "pulse");
        return Event.pulse(start, intensity, sharpness, width);
    }
    private static double number(JsonReader reader) throws IOException {
        check(reader.peek() == JsonToken.NUMBER, "number");
        return reader.nextDouble();
    }
    private static int integer(JsonReader reader) throws IOException {
        double value = number(reader);
        check(value == (int) value, "integer");
        return (int) value;
    }
    private static void check(boolean ok, String name) {
        if (!ok)
            throw new IllegalArgumentException(name);
    }

    public static String encode(HapticPattern pattern) {
        StringWriter text = new StringWriter();
        try (JsonWriter writer = new JsonWriter(text)) {
            writer.beginObject().name("version").value(VERSION).name("events").beginArray();
            for (Event e : pattern.events) {
                writer.beginObject().name("startMs").value(e.startMs).name("sharpness").value(e.sharpness);
                if (e.isPulse()) {
                    writer.name("widthMs")
                        .value(e.durationMs)
                        .name("intensity")
                        .value(e.points.get(0).intensity);
                } else {
                    writer.name("points").beginArray();
                    for (Point p : e.points) {
                        writer.beginArray().value(p.timeMs).value(p.intensity);
                        if (p.sharpness != null)
                            writer.value(p.sharpness);
                        writer.endArray();
                    }
                    writer.endArray();
                }
                writer.endObject();
            }
            writer.endArray().endObject();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return text.toString();
    }
}
