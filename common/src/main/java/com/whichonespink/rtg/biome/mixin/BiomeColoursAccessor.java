package com.whichonespink.rtg.biome.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

/**
 * Exposes biome climate, special effects and environment attributes to RTG's climate and colour code.
 *
 * <p>BiomeClimateOverrides uses the climate accessors, while BiomeColours replaces effects and attributes
 * when applying or restoring a palette. These setters mutate the resolved biome instance. Callers own the
 * lifecycle and must preserve any native values needed for later restoration.
 */
@Mixin(Biome.class)
public interface BiomeColoursAccessor {

    @Accessor("climateSettings")
    Biome.ClimateSettings rtg$climate();

    @Mutable
    @Accessor("climateSettings")
    void rtg$climate(Biome.ClimateSettings value);

    @Mutable
    @Accessor("specialEffects")
    void rtg$effects(BiomeSpecialEffects value);

    @Mutable
    @Accessor("attributes")
    void rtg$attributes(EnvironmentAttributeMap value);
}
