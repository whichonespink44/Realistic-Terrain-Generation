package com.whichonespink.rtg.neoforge;

import net.minecraft.world.level.biome.Biome;

/**
 * Stores RTG's runtime climate override separately from NeoForge's original biome information.
 */
public interface NeoForgeBiomeClimate {

    void rtg$climateOverride(Biome.ClimateSettings climate);
}
