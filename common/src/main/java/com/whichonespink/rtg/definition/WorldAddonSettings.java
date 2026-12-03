package com.whichonespink.rtg.definition;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.pinklib.io.JsonDocumentFile;

/**
 * Freezes an addon's creation choices without requiring that addon to decode the world later.
 * Missing choices only opt in before Minecraft has initialized the world. Removing an addon leaves its
 * file intact, but no contributor runs to apply it until the addon is installed again.
 */
public final class WorldAddonSettings {

    private static final JsonDocumentFile<JsonObject> FILE = new JsonDocumentFile<>(JsonObject.class, 65536);

    public static JsonObject load(Path root, String provider, boolean newWorld, Map<String, String> selected,
                                  Supplier<JsonObject> defaults) throws IOException {

        if (!provider.matches("[a-z0-9_\\-]+")) {
            throw new IllegalArgumentException("Invalid addon provider " + provider);
        }

        Path path = root.resolve("rtg/addons").resolve(provider + ".json");
        if (Files.exists(path)) {
            return FILE.read(path);
        }

        if (!newWorld) {
            return null;
        }

        JsonObject settings;
        if (selected.containsKey(provider)) {
            settings = JsonParser.parseString(selected.get(provider)).getAsJsonObject();
        }
        else {
            settings = defaults.get();
        }

        if (settings == null) {
            throw new IOException("Missing creation settings for " + provider);
        }

        Files.createDirectories(path.getParent());
        FILE.write(path, settings);
        return settings.deepCopy();
    }

    public static boolean hasSavedChoices(Path root) throws IOException {

        Path directory = root.resolve("rtg/addons");
        if (!Files.isDirectory(directory)) {
            return false;
        }

        try (var paths = Files.newDirectoryStream(directory, "*.json")) {
            return paths.iterator().hasNext();
        }
    }

    private WorldAddonSettings() {

    }
}
