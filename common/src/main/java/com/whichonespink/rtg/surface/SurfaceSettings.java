package com.whichonespink.rtg.surface;

import java.util.Map;
import java.util.TreeMap;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.surface.rule.BadlandsStrata;
import com.whichonespink.rtg.surface.rule.BadlandsSurfaceRule;
import com.whichonespink.rtg.surface.water.OceanFloorMaterials;

/**
 * Groups biome-specific rock overrides, ground and water settings, ocean materials and badlands slopes.
 * Global rock defaults live separately in GenerationSettings.mountain and are combined during rule assembly.
 *
 * <p>The constructor copies maps and validates biome IDs and slope ranges. Updates return new settings.
 * Removing a rock override restores global selection, while an absent badlands entry uses the rule's default
 * slope threshold. The ground book owns the remaining per-biome surface choices.
 */
public record SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground,
                              Map<String, Double> badlandsSlopes, OceanFloorMaterials oceanFloor,
                              BadlandsStrata badlandsStrata) {

    public SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground) {

        this(rocks, ground, Map.of());
    }

    public SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground,
                           Map<String, Double> badlandsSlopes) {

        this(rocks, ground, badlandsSlopes, null);
    }

    public SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground,
                           Map<String, Double> badlandsSlopes, OceanFloorMaterials oceanFloor) {

        this(rocks, ground, badlandsSlopes, oceanFloor, null);
    }

    public BadlandsStrata badlandsMaterials() {

        return badlandsStrata == null ? BadlandsStrata.defaults() : badlandsStrata;
    }

    public OceanFloorMaterials oceanMaterials() {

        return oceanFloor == null ? OceanFloorMaterials.defaults() : oceanFloor;
    }

    public SurfaceSettings {

        rocks = rocks == null ? Map.of() : Map.copyOf(rocks);
        for (String key : rocks.keySet()) {
            Identifier.parse(key);
        }

        if (ground == null) {
            ground = SurfaceBook.empty();
        }

        badlandsSlopes = badlandsSlopes == null ? Map.of() : Map.copyOf(badlandsSlopes);
        for (var entry : badlandsSlopes.entrySet()) {
            Identifier.parse(entry.getKey());
            double value = entry.getValue();
            if (!Double.isFinite(value) || value < 0 || value > 3) {
                throw new IllegalArgumentException("Invalid Badlands surface slope");
            }
        }
    }

    public static SurfaceSettings defaults() {

        return new SurfaceSettings(Map.of(), SurfaceBook.empty());
    }

    public SurfaceSettings ground(SurfaceBook value) {

        return new SurfaceSettings(rocks, value, badlandsSlopes, oceanFloor, badlandsStrata);
    }

    public SurfaceSettings rock(String biome, RockSurfaceSettings value) {

        var copy = new TreeMap<>(rocks);
        if (value == null) {
            copy.remove(biome);
        }
        else {
            copy.put(biome, value);
        }

        return new SurfaceSettings(copy, ground, badlandsSlopes, oceanFloor, badlandsStrata);
    }

    public double badlandsSlope(String biome) {

        return badlandsSlopes.getOrDefault(biome, BadlandsSurfaceRule.DEFAULT_SLOPE);
    }

    public SurfaceSettings badlandsSlope(String biome, double value) {

        var copy = new TreeMap<>(badlandsSlopes);
        if (value == BadlandsSurfaceRule.DEFAULT_SLOPE) {
            copy.remove(biome);
        }
        else {
            copy.put(biome, value);
        }

        return new SurfaceSettings(rocks, ground, copy, oceanFloor, badlandsStrata);
    }
}
