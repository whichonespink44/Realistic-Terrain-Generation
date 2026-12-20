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
import com.whichonespink.rtg.surface.RegionalPainter;
import com.whichonespink.rtg.surface.SurfaceRuntime;

/**
 * Filters generation snow after vanilla eligibility, leaving weather and water freezing alone.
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

        var features = WorldGenerationPolicies.get(context.chunkGenerator()).features();
        if (features.suppressInitialIcebergSnow()
            && (at.is(Biomes.FROZEN_OCEAN) || at.is(Biomes.DEEP_FROZEN_OCEAN))
            && (ground.is(Blocks.PACKED_ICE) || ground.is(Blocks.BLUE_ICE))) {
            return false;
        }

        var key = at.unwrapKey().orElse(null);
        if (key == null) {
            return true;
        }

        var book = SurfaceRuntime.book(context.level(), context.chunkGenerator());
        var painter = book.variants() == null ? null : RegionalPainter.forWorld(context.level());
        if (painter != null) {
            var below = level.getBiome(pos.below()).unwrapKey().orElse(null);
            if (below != null) {
                var selected = painter.select(below.identifier().toString(), pos.getX(), pos.getZ());
                if (selected != null) {
                    return selected.treatment().initialSnow().allowsLayer(ground);
                }
            }
        }

        return book.initialSnow(key.identifier().toString()).allowsLayer(ground);
    }
}
