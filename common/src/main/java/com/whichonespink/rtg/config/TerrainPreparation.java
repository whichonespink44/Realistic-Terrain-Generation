package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Global performance policy, independent of saved world generation settings.
 */
public enum TerrainPreparation {

    STANDARD("Standard"),
    OPTIMISED("Optimised"),
    AGGRESSIVE("Aggressive");

    private static final String KEY = "terrain_preparation";
    private static final Json5Document DEFAULTS = ConfigValues.defaults("""
        {
          // Applies to all RTG worlds on the next server start or single-player world load.
          // standard keeps vanilla preparation and lifetime. Use this to troubleshoot mod conflicts.
          // optimised releases cached terrain calculations after carving.
          // aggressive also delays chunk preparation during biome selection on unblended terrain.
          terrain_preparation: "aggressive"
        }
        """);

    private final String label;

    TerrainPreparation(String label) {

        this.label = label;
    }

    public String label() {

        return label;
    }

    public boolean releaseAfterCarving() {

        return this != STANDARD;
    }

    public boolean deferDuringBiomes() {

        return this == AGGRESSIVE;
    }

    public static SettingsLoad<TerrainPreparation> load(Path path) {

        var values = ConfigValues.load(path, DEFAULTS, Map.of());
        String mode = values.string(KEY, "aggressive").trim();
        for (TerrainPreparation candidate : values()) {
            if (candidate.name().equalsIgnoreCase(mode)) {
                return values.result(candidate);
            }
        }

        values.warn(KEY, "expected standard, optimised or aggressive, using aggressive");
        return values.result(AGGRESSIVE);
    }

    public void save(Path path) throws IOException {

        var snapshot = ConfigFileSnapshot.read(path);
        var document = snapshot.exists() ? Json5Document.parse(snapshot.text()) : DEFAULTS;
        var selected = new JsonPrimitive(name().toLowerCase(Locale.ROOT));
        snapshot.saveValidated(document.withValue(List.of(KEY), selected).text());
    }
}
