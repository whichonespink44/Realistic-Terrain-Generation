package com.whichonespink.rtg.compat.wilderwild;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Selects covered WW cave regions using the existing column geography.
 */
public final class WilderWildCaves {

    public static BiomeChoice select(Climate.Sampler sampler, int x, int y, int z, TerrainSignals signals,
                                     double height, double seaLevel, BiomeChoice original,
                                     PlacementDefinitions definitions) {

        if (original.biome().equals("deep_dark") || original.biome().equals("minecraft:deep_dark")) {
            return original;
        }

        double cover = height - y;
        String id;
        if (cover >= 24 && y >= -16 && height >= seaLevel + 48 && signals.t() < -0.35
            && signals.e() < -0.22 && signals.c() > 0) {
            id = "wilderwild:frozen_caves";
        }
        else if (cover >= 40 && y < -16 && signals.t() > 0.2 && signals.h() < 0.2
            && signals.e() > -0.35) {
            id = "wilderwild:magmatic_caves";
        }
        else if (cover >= 24 && y < seaLevel - 24 && height < seaLevel && signals.c() < 0
            && signals.h() > -0.1) {
            id = "wilderwild:mesoglea_caves";
        }
        else {
            return original;
        }

        if (!WilderWildBiomes.caveEnabled(id) || definitions.excluded(id)) {
            return original;
        }

        long seed = 0;
        var routing = RiverRouting.find(sampler.weirdness());
        if (routing != null && routing.woodlands() != null) {
            seed = routing.woodlands().species().seed();
        }

        long region = RegionalChoice.key(seed ^ 0x574943415645L, x, z, signals.t(), signals.h());
        double share = (RegionalChoice.mix(region ^ id.hashCode()) >>> 11) * 0x1.0p-53;
        if (share >= 0.55) {
            return original;
        }

        return new BiomeChoice(id, "V", "Covered Wilder Wild cave region");
    }

    private WilderWildCaves() {

    }
}
