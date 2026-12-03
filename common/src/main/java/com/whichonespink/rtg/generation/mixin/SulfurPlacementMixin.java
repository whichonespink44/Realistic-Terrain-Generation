package com.whichonespink.rtg.generation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.BuriedPlacement;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Clips exposed blocks from the two vanilla sulfur-spring configured features in natural RTG generation.
 * Other feature IDs, disabled suppression and calls already inside a buried scope use the original path.
 *
 * <p>A bounded footprint around the origin supplies the BuriedPlacement scope. Native placement runs
 * with its original random source and return value. The scope closes before an optional marker is
 * attempted, and marker eligibility depends on what was clipped and retained.
 */
@Mixin(ConfiguredFeature.class)
public abstract class SulfurPlacementMixin {

    @WrapMethod(method = "place")
    private boolean rtg$buriedSulfur(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos,
                                     Operation<Boolean> original) {

        if (BuriedPlacement.current() != null || !GenerationProtection.natural(level, generator)
            || !WorldGenerationPolicies.get(generator).exposure().suppressSulfurSprings()) {
            return original.call(level, generator, random, pos);
        }

        var id = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .getKey((ConfiguredFeature<?, ?>) (Object) this);
        if (id == null || !id.getNamespace().equals("minecraft")
            || !(id.getPath().equals("sulfur_spring") || id.getPath().equals("rooted_sulfur_spring"))) {
            return original.call(level, generator, random, pos);
        }

        // Native templates are at most 16x16. Surrounding tuff scatter reaches ten blocks.
        var bounds = new BoundingBox(pos.getX() - 12, level.getMinY(), pos.getZ() - 12,
            pos.getX() + 12, level.getMaxY() - 1, pos.getZ() + 12);
        var scope = new BuriedPlacement(level, bounds,
            !WorldGenerationPolicies.get(generator).exposure().suppressSulfurMarker(), true);
        boolean placed;
        try (scope) {
            placed = original.call(level, generator, random, pos);
        }

        scope.finish();
        return placed;
    }
}
