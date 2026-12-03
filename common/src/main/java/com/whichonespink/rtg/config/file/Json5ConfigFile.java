package com.whichonespink.rtg.config.file;

import com.whichonespink.rtg.config.json5.Json5Document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Loads JSON5 config text, adds missing defaults and maintains RTG help blocks through Json5Document.
 *
 * <p>Read or parse failures return defaults without replacing the unreadable file. If saving an updated
 * document fails, its values remain available in memory with a warning. Typed validation happens separately,
 * so invalid setting values aren't silently rewritten.
 *
 * <p>Initial contents can differ from later defaults. Sparse override files use this distinction to seed
 * their first creation without restoring overrides that the user later removes.
 */
public final class Json5ConfigFile {

    private Json5ConfigFile() {

    }

    public record Loaded(Json5Document document, List<String> warnings, boolean written) {

        public Loaded {

            warnings = List.copyOf(warnings);
        }
    }

    public static Loaded load(Path path, Json5Document defaults, Map<String, String> help) {

        return load(path, defaults, defaults, help);
    }

    /**
     * Sparse override files seed only their first creation. Removed values must stay removed.
     */
    public static Loaded load(Path path, Json5Document initial, Json5Document defaults, Map<String, String> help) {

        return load(path, initial, defaults, help, Map.of());
    }

    public static Loaded load(Path path, Json5Document initial, Json5Document defaults, Map<String, String> help,
                              Map<String, String> aliases) {

        ConfigFileSnapshot snapshot;
        Json5Document original;
        try {
            snapshot = ConfigFileSnapshot.read(path);
            original = initial;
            if (snapshot.exists()) {
                original = Json5Document.parse(snapshot.text());
            }
        }
        catch (IOException exception) {
            return failure(path, defaults, "Could not read config; using defaults", exception);
        }

        Json5Document updated;
        try {
            updated = original;
            for (var alias : aliases.entrySet()) {
                int separator = alias.getKey().indexOf('.');
                updated = updated.renameSetting(alias.getKey().substring(0, separator),
                    alias.getKey().substring(separator + 1), alias.getValue());
            }

            updated = updated.withDefaults(defaults);
            for (var entry : help.entrySet()) {
                updated = updated.withHelp(entry.getKey(), entry.getValue());
            }
        }
        catch (IOException exception) {
            return failure(path, original, "Could not update config; original retained", exception);
        }

        try {
            boolean written = snapshot.saveValidated(updated.text());
            return new Loaded(updated, List.of(), written);
        }
        catch (IOException exception) {
            return failure(path, updated, "Could not save config; using validated settings in memory", exception);
        }
    }

    private static Loaded failure(Path path, Json5Document document, String action, IOException exception) {

        return new Loaded(document, List.of(path + ": " + action + ": " + exception.getMessage()), false);
    }
}
