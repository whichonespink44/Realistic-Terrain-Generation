package com.whichonespink.rtg.surface.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.SnowAndFreezeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Filters initial snow placement by SnowAndFreezeFeature in RTG worlds.
 * Vanilla's snow eligibility test runs first, and a failed test is never overridden.
 *
 * <p>Enabled policies reject snow on packed or blue ice in frozen oceans and limit Jagged/Frozen Peaks snow to
 * snow-block ground. This hook doesn't alter water freezing, later weather or manual snow placement.
 * The peaks decision uses the painted ground material without resampling terrain.
 */
@Mixin(SnowAndFreezeFeature.class)
public class InitialSnowMixin {

    @WrapOperation(method = "place", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;shouldSnow(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean rtg$initialSnow(Biome biome, LevelReader level, BlockPos pos, Operation<Boolean> original,
                                    FeaturePlaceContext<NoneFeatureConfiguration> context) {

        if (!original.call(biome, level, pos)) {
            return false;
        }

        if (!GenerationIdentity.rtg(context.chunkGenerator())) {
            return true;
        }

        var at = level.getBiome(pos);
        var ground = level.getBlockState(pos.below());

        // Initial iceberg palette is ice-only. Keep water freezing and later weather vanilla.
        if (WorldGenerationPolicies.get(context.chunkGenerator()).features().suppressInitialIcebergSnow()
            && (at.is(Biomes.FROZEN_OCEAN) || at.is(Biomes.DEEP_FROZEN_OCEAN)) && (ground.is(
            Blocks.PACKED_ICE) || ground.is(Blocks.BLUE_ICE))) {
            return false;
        }

        if (!WorldGenerationPolicies.get(
            context.chunkGenerator()).features().restrictInitialJaggedPeaksSnow() || (!at.is(
            Biomes.JAGGED_PEAKS) && !at.is(Biomes.FROZEN_PEAKS))) {
            return true;
        }

        // Surface painting already records the snowfields in their supporting material.
        // No terrain resampling, cleanup writes, or changes to water freezing.
        return ground.is(Blocks.SNOW_BLOCK);
    }
}
