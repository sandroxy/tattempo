package com.sandrox.tattempo.bridge;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.sandrox.tattempo.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class CommandsTest {
    @Test
    public void validateSessionAndReceipts() throws IOException, JSONException {
        var test = InstrumentationRegistry.getInstrumentation();
        JSONObject catalog;
        try (InputStream stream = test.getContext().getAssets().open("presets.json");
             BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            catalog = new JSONObject(String.join("\n", reader.lines().toArray(String[] ::new)));
        }
        assertEquals(Preset.values().length, catalog.length());
        test.runOnMainSync(() -> {
            Commands c = new Commands(new HapticPlayer(test.getTargetContext()));
            try {
                JSONObject q = c.execute("open", new JSONObject());
                assertEquals("stale", c.execute("close", new JSONObject()).getString("code"));
                for (Preset p : Preset.values()) {
                    String name = Commands.camel(p);
                    JSONObject result = c.execute("preset", q.put("name", name));
                    HapticPattern expected = PatternJSON.decode(catalog.getJSONObject(name).toString());
                    assertEquals(name, PatternJSON.encode(expected), result.getString("document"));
                    assertEquals(expected.events.size(), result.getInt("eventCount"));
                    assertEquals(p.pattern.durationMs, result.getInt("durationMs"));
                    assertEquals(PatternJSON.encode(p.pattern), result.getString("document"));
                }
                q.put("intervalMs", 40)
                    .put("intensity", 0.8)
                    .put("sharpness", 0.5)
                    .put("widthMs", 12)
                    .put("count", 8);
                String doc = c.execute("pulseTrain", q).getString("document");
                q.put("document", doc).put("other", doc).put("speed", 2);
                assertEquals(146, c.execute("inspect", q).getInt("durationMs"));
                assertThrows(
                    IllegalArgumentException.class, () -> c.execute("inspect", q.put("speed", true)));
                if (!q.getBoolean("available")) {
                    assertThrows(HapticPlayer.Rejected.class, () -> c.execute("startRhythm", q));
                    return;
                }
                assertTrue(c.execute("compare", q).getBoolean("same"));
                assertEquals("running", c.execute("startRhythm", q).getString("status"));
                q.put("id", "1");
                assertEquals("paused", c.execute("pause", q).getString("status"));
                assertEquals("running", c.execute("resume", q).getString("status"));
                c.execute("startLoop", q.put("priority", "important"));
                assertEquals("stale", c.execute("stop", q).getString("code"));
                assertEquals("replaced", c.execute("status", q).getString("status"));
                c.active(false);
                assertEquals("inactive", c.execute("status", q.put("id", "2")).getString("status"));
            } catch (JSONException e) {
                throw new AssertionError(e);
            } finally {
                c.close();
            }
        });
    }
}
