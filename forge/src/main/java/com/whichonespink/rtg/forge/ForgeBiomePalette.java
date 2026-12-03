package com.whichonespink.rtg.forge;

import net.minecraft.world.level.biome.BiomeSpecialEffects;

/**
 * Carries an explicit RTG palette replacement separately from Forge's biome modifier data.
 */
public interface ForgeBiomePalette {

    void rtg$paletteEffects(BiomeSpecialEffects effects);
}
