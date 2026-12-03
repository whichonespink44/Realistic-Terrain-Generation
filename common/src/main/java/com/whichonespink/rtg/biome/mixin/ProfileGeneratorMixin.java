package com.whichonespink.rtg.biome.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Delegates biome-source selection when a native noise chunk generator is constructed.
 *
 * <p>RtgBiomeSource.select decides whether the settings need RTG placement and preserves the underlying
 * fallback source. Keeping that decision in one place also handles unbound registry holders and existing
 * RTG sources without nesting wrappers here.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class ProfileGeneratorMixin {

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static BiomeSource rtg$profiles(BiomeSource value, BiomeSource original, Holder<NoiseGeneratorSettings> settings) {

        return RtgBiomeSource.select(value, settings);
    }
}
