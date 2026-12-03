package com.whichonespink.rtg.surface.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.surface.rule.IndexedSurfaceSequence;
import com.whichonespink.rtg.surface.biome.SurfaceGeography;
import com.whichonespink.rtg.surface.water.CoastalCliffConnection;
import com.whichonespink.rtg.surface.biome.SurfaceBiomeLookup;

/**
 * Limits surface-rule preparation optimizations to complete-mode RTG surface builds.
 * Installs surface biome lookup and coastal connection state for this build only.
 *
 * <p>The active flag and lookup are thread-local and scoped to the wrapped call. Ineligible builds clear
 * the lookup for their duration. Finally restores both previous values, so failures or nested calls don't
 * leave another build using this call's state.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class SurfaceSequenceScopeMixin {

    @WrapMethod(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;"
        + "Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;"
        + "Lnet/minecraft/world/level/chunk/ChunkAccess;)V")
    private void rtg$sequenceScope(WorldGenRegion region, StructureManager structures, RandomState random,
                                   ChunkAccess chunk, Operation<Void> original) {

        Boolean previous = IndexedSurfaceSequence.ACTIVE.get();
        boolean active = GenerationProtection.active((ChunkGenerator) (Object) this);
        IndexedSurfaceSequence.ACTIVE.set(active);
        SurfaceBiomeLookup previousLookup = SurfaceBiomeLookup.CURRENT.get();
        if (active && !Boolean.getBoolean("rtg.disableSurfaceBiomeLookup")) {
            SurfaceBiomeLookup.CURRENT.set(new SurfaceBiomeLookup());
        }
        else {
            SurfaceBiomeLookup.CURRENT.remove();
        }

        CoastalCliffConnection previousConnection = CoastalCliffConnection.CURRENT.get();
        var source = ((ChunkGenerator) (Object) this).getBiomeSource();
        if (active && source instanceof SurfaceGeography geography) {
            CoastalCliffConnection.CURRENT.set(
                new CoastalCliffConnection(geography, random.sampler(), region.getSeaLevel()));
        }
        else {
            CoastalCliffConnection.CURRENT.remove();
        }

        try {
            original.call(region, structures, random, chunk);
        }
        finally {
            if (previousConnection == null) {
                CoastalCliffConnection.CURRENT.remove();
            }
            else {
                CoastalCliffConnection.CURRENT.set(previousConnection);
            }

            if (previousLookup == null) {
                SurfaceBiomeLookup.CURRENT.remove();
            }
            else {
                SurfaceBiomeLookup.CURRENT.set(previousLookup);
            }

            if (previous == null) {
                IndexedSurfaceSequence.ACTIVE.remove();
            }
            else {
                IndexedSurfaceSequence.ACTIVE.set(previous);
            }
        }
    }
}
