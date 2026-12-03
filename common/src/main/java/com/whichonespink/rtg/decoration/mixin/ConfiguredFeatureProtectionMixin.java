package com.whichonespink.rtg.decoration.mixin;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Stops selected registered configured features before they run during RTG's natural generation.
 * It handles vanilla ice features in frozen biomes, azalea trees in generation regions, and the feature
 * suppression rules supplied by GenerationProtection.
 *
 * <p>Unregistered configured features and calls outside the natural-generation guard are left alone.
 * Cancelling here skips the entire feature call, unlike the per-block checks used for ore deposits.
 */
@Mixin(ConfiguredFeature.class)
public abstract class ConfiguredFeatureProtectionMixin {

    @Unique
    private static final Identifier RTG_AZALEA_TREE = Identifier.withDefaultNamespace("azalea_tree");
    @Unique
    private static final Set<Identifier> RTG_ICE_FEATURES = Set.of(Identifier.withDefaultNamespace("iceberg_packed"),
        Identifier.withDefaultNamespace("iceberg_blue"), Identifier.withDefaultNamespace("blue_ice"));

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void rtg$features(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos,
                              CallbackInfoReturnable<Boolean> cir) {

        if (!GenerationProtection.natural(level, generator)) {
            return;
        }

        var id = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .getKey((ConfiguredFeature<?, ?>) (Object) this);
        if (id == null) {
            return;
        }

        if (WorldGenerationPolicies.get(generator).features().suppressVanillaIcebergs() && RTG_ICE_FEATURES.contains(
            id)) {
            var biome = level.getBiome(pos.atY(level.getSeaLevel())).unwrapKey();
            if (biome.isPresent() && Icebergs.frozen(biome.get().identifier().toString())) {
                cir.setReturnValue(false);
                return;
            }
        }

        if (level instanceof WorldGenRegion && RTG_AZALEA_TREE.equals(id)
            && WorldGenerationPolicies.get(generator).suppressAzaleaTreeGen()) {
            cir.setReturnValue(false);
            return;
        }

        if (GenerationProtection.suppressFeature(generator, id)) {
            cir.setReturnValue(false);
        }
    }
}
