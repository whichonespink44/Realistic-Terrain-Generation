package com.whichonespink.rtg.generation.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Excludes trail-ruin starts from the list used to build structure terrain influence.
 * This prevents their terrain adaptation from reshaping the ground when exposed ruins are suppressed.
 *
 * <p>The hook resolves the server through StructureManager and applies only to active RTG generators
 * with that policy enabled. Other starts retain their order. It doesn't remove the actual structure,
 * whose placed blocks are handled separately by BuriedStructureMixin.
 */
@Mixin(Beardifier.class)
public abstract class TrailRuinsTerrainMixin {

    @WrapOperation(method = "forStructuresInChunk", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/StructureManager;startsForStructure(Lnet/minecraft/world/level/ChunkPos;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<StructureStart> rtg$naturalGround(StructureManager manager, ChunkPos chunk,
                                                          Predicate<Structure> predicate,
                                                          Operation<List<StructureStart>> original) {

        var starts = original.call(manager, chunk, predicate);
        var level = ((StructureManagerAccessor) manager).rtg$level();
        ServerLevel server = null;
        if (level instanceof WorldGenRegion region) {
            server = region.getLevel();
        }
        else if (level instanceof ServerLevel serverLevel) {
            server = serverLevel;
        }

        if (starts.isEmpty() || server == null || !WorldGenerationPolicies.get(
            server.getChunkSource().getGenerator()).structures().suppressExposedTrailRuins()
            || !GenerationProtection.active(server.getChunkSource().getGenerator())) {
            return starts;
        }

        var filtered = new ArrayList<StructureStart>(starts.size());
        for (var start : starts) {
            var id = manager.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
            if (!Identifier.withDefaultNamespace("trail_ruins").equals(id)) {
                filtered.add(start);
            }
        }

        return filtered;
    }
}
