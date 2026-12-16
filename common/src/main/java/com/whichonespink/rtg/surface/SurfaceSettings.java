package com.whichonespink.rtg.surface;

import java.util.Map;
import java.util.TreeMap;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.surface.water.OceanFloorMaterials;

public record SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground,
                              OceanFloorMaterials oceanFloor) {

    public SurfaceSettings(Map<String, RockSurfaceSettings> rocks, SurfaceBook ground) {

        this(rocks, ground, null);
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
    }

    public static SurfaceSettings defaults() {

        return new SurfaceSettings(Map.of(), SurfaceBook.empty());
    }

    public SurfaceSettings ground(SurfaceBook value) {

        return new SurfaceSettings(rocks, value, oceanFloor);
    }

    public SurfaceSettings rock(String biome, RockSurfaceSettings value) {

        var copy = new TreeMap<>(rocks);
        if (value == null) {
            copy.remove(biome);
        }
        else {
            copy.put(biome, value);
        }

        return new SurfaceSettings(copy, ground, oceanFloor);
    }
}
