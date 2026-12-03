package com.whichonespink.rtg.forge;

import net.minecraft.world.level.biome.Biome;

/**
 * Stores RTG's runtime climate override separately from Forge's original biome information.
 */
public interface ForgeBiomeClimate {

    void rtg$climateOverride(Biome.ClimateSettings climate);
}
