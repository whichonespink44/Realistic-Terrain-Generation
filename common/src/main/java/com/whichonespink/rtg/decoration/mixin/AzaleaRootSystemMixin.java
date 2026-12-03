package com.whichonespink.rtg.decoration.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.RootSystemFeature;
import net.minecraft.world.level.levelgen.feature.configurations.RootSystemConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.decoration.feature.azalea.AzaleaRootPatch;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Suppresses the vanilla azalea tree while preserving its buried root system during natural generation.
 * The tree replacement only applies to the registered vanilla root configuration and its unmodified
 * azalea placement, after native ground and space checks have accepted the candidate.
 *
 * <p>An optional AzaleaRootPatch replaces the surface tree. Its success doesn't decide whether buried
 * roots are generated. When both tree and marker are suppressed, exposed rooted-dirt writes are also
 * skipped after the native block provider has consumed its randomness.
 */
@Mixin(RootSystemFeature.class)
public abstract class AzaleaRootSystemMixin {

    @WrapOperation(method = "placeDirtAndTree", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/placement/PlacedFeature;place("
            + "Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;"
            + "Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z"))
    private static boolean rtg$rootMarker(PlacedFeature tree, WorldGenLevel level, ChunkGenerator generator,
                                          RandomSource random, BlockPos pos, Operation<Boolean> original,
                                          @Local(argsOnly = true) RootSystemConfiguration roots) {

        var config = WorldGenerationPolicies.get(level);
        if (config.suppressAzaleaTreeGen() && GenerationProtection.natural(level, generator)
            && tree.feature().is(TreeFeatures.AZALEA_TREE) && tree.placement().isEmpty()) {
            var registry = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE);
            var vanillaRoots = registry.get(CaveFeatures.ROOTED_AZALEA_TREE);
            if (vanillaRoots.isPresent() && vanillaRoots.get().value().config() == roots) {

                // Native root-system ground and space checks have already accepted this candidate.
                if (!config.suppressAzaleaMarker()) {
                    AzaleaRootPatch.place(level, pos.below(), random);
                }

                // Optional surface clues must not decide whether the buried roots survive.
                return true;
            }
        }

        return original.call(tree, level, generator, random, pos);
    }

    @WrapOperation(method = "placeRootedDirt", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/WorldGenLevel;setBlock("
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private static boolean rtg$coveredRoots(WorldGenLevel level, BlockPos pos, BlockState state, int flags,
                                            Operation<Boolean> original,
                                            @Local(argsOnly = true) RootSystemConfiguration roots) {

        var config = WorldGenerationPolicies.get(level);
        if (config.suppressAzaleaTreeGen() && config.suppressAzaleaMarker() && state.is(Blocks.ROOTED_DIRT)
            && level instanceof WorldGenRegion region
            && GenerationProtection.natural(level, region.getLevel().getChunkSource().getGenerator())) {
            var vanillaRoots = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
                .get(CaveFeatures.ROOTED_AZALEA_TREE);
            var tree = roots.treeFeature().value();
            if (vanillaRoots.isPresent() && vanillaRoots.get().value().config() == roots
                && tree.feature().is(TreeFeatures.AZALEA_TREE) && tree.placement().isEmpty()
                && level.isEmptyBlock(pos.above())) {

                // The native block provider has already consumed its randomness. Only skip the exposed write.
                return false;
            }
        }

        return original.call(level, pos, state, flags);
    }
}
