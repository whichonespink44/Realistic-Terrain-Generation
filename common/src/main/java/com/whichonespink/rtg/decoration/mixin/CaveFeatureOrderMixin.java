package com.whichonespink.rtg.decoration.mixin;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;

import com.whichonespink.rtg.decoration.nativefeature.CaveFeatureOrder;

/**
 * Installs RTG's cave-aware feature ordering when a chunk generator is constructed.
 *
 * <p>CaveFeatureOrder decides whether the biome source needs wrapping. The replacement remains lazy
 * and memoized, allowing established feature indices to be preserved without eagerly resolving the
 * generator's feature list here.
 */
@Mixin(ChunkGenerator.class)
public abstract class CaveFeatureOrderMixin {

    @Shadow
    @Final
    @Mutable
    private Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep;

    @Inject(method = "<init>(Lnet/minecraft/world/level/biome/BiomeSource;Ljava/util/function/Function;)V",
        at = @At("RETURN"))
    private void rtg$preserveFeatureSeeds(BiomeSource source,
                                          Function<Holder<Biome>, BiomeGenerationSettings> settings,
                                          CallbackInfo callback) {

        featuresPerStep = CaveFeatureOrder.wrap(source, settings, featuresPerStep);
    }
}
