package com.whichonespink.rtg.generation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.BuriedPlacement;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Wraps natural trail-ruin placement in a BuriedPlacement scope when exposed ruins are suppressed.
 * Native placement still handles pieces, processors and loot, while the block hook clips writes.
 *
 * <p>Only the chunk containing the first piece's centre can request a marker. The scope uses the supplied
 * chunk placement bounds and closes before marker placement. Other structures and placement paths call
 * the original method directly.
 */
@Mixin(StructureStart.class)
public abstract class BuriedStructureMixin {

    @WrapMethod(method = "placeInChunk")
    private void rtg$buried(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                            RandomSource random,
                            BoundingBox chunk, ChunkPos chunkPos, Operation<Void> original) {

        var start = (StructureStart) (Object) this;
        var policy = WorldGenerationPolicies.get(generator).structures();
        var id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
        if (!GenerationProtection.natural(level, generator) || !policy.suppressExposedTrailRuins()
            || !Identifier.withDefaultNamespace("trail_ruins").equals(id) || start.getPieces().isEmpty()) {
            original.call(level, manager, generator, random, chunk, chunkPos);
            return;
        }

        var anchor = start.getPieces().getFirst().getBoundingBox().getCenter();
        boolean marker = !policy.suppressTrailRuinsMarker() && new ChunkPos(anchor.getX() >> 4,
            anchor.getZ() >> 4).equals(chunkPos);
        var scope = new BuriedPlacement(level, chunk, marker, false);
        try (scope) {
            original.call(level, manager, generator, random, chunk, chunkPos);
        }

        scope.finish();
    }
}
