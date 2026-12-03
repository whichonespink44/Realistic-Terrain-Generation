package com.whichonespink.rtg;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonParser;

/**
 * Loads the bundled performance-switch descriptions for generated config help text.
 *
 * <p>The JSON resource is read once and rendered as plain text. This class neither reads nor changes the
 * switch values. JVM arguments remain the authority for those switches, independently of the config file
 * that displays their documentation.
 */
public final class PerformanceGuide {

    private static final String TEXT = read();

    private PerformanceGuide() {

    }

    public static String text() {

        return TEXT;
    }

    private static String read() {

        try (var stream = PerformanceGuide.class.getResourceAsStream("/rtg-performance-guide.json")) {
            if (stream == null) {
                throw new IOException("Missing bundled performance guide");
            }

            var guide = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var text = new StringBuilder(guide.get("title").getAsString()).append("\n");
            for (var instruction : guide.getAsJsonArray("instructions")) {
                text.append("\n").append(instruction.getAsString());
            }

            for (var entry : guide.getAsJsonObject("jvm_arguments").entrySet()) {
                text.append("\n\n").append(entry.getKey()).append("\n").append(entry.getValue().getAsString());
            }

            return text.toString();
        }
        catch (IOException exception) {
            throw new IllegalStateException("Could not read bundled RTG performance guide", exception);
        }
    }
}
