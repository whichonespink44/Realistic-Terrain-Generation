package com.whichonespink.rtg.neoforge;

import net.minecraft.world.level.biome.BiomeSpecialEffects;

/**
 * Carries an explicit RTG palette replacement separately from NeoForge's biome modifier data.
 */
public interface NeoForgeBiomePalette {

    void rtg$paletteEffects(BiomeSpecialEffects effects);
}
