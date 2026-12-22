package com.sandrox.tattempo;

import static org.junit.Assert.*;

import android.content.res.AssetManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class DocumentTest {
    private BufferedReader read(String name) throws IOException {
        AssetManager assets = InstrumentationRegistry.getInstrumentation().getContext().getAssets();
        return new BufferedReader(new InputStreamReader(assets.open(name), StandardCharsets.UTF_8));
    }

    @Test
    public void portableDocument() throws IOException {
        try (BufferedReader reader = read("pattern.json")) {
            HapticPattern p = PatternJSON.decode(String.join("\n", reader.lines().toArray(String[] ::new)));
            assertEquals(304, p.durationMs);
            assertEquals(11, p.events.get(0).durationMs);
            assertEquals(.6, p.events.get(1).sharpnessAt(48), 1e-9);
            roundTrip(p);
            for (Preset preset : Preset.values()) roundTrip(preset.pattern);
        }
    }
    private void roundTrip(HapticPattern p) {
        String json = PatternJSON.encode(p);
        assertEquals(json, PatternJSON.encode(PatternJSON.decode(json)));
    }

    @Test
    public void malformedDocuments() throws IOException {
        try (BufferedReader reader = read("invalid-patterns.jsonl")) {
            int count = 0;
            for (String element : reader.lines().toArray(String[] ::new)) {
                count++;
                assertThrows(element, IllegalArgumentException.class, () -> PatternJSON.decode(element));
            }
            assertEquals(19, count);
            assertThrows(
                IllegalArgumentException.class, () -> PatternJSON.decode(new String(new char[131073])));
        }
    }
}
