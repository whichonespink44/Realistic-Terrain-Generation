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

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.surface.SurfaceMaterial;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;
import com.whichonespink.rtg.surface.water.WaterlineStoneCaps;

/**
 * Scopes iceberg suppression and shore-palette blending around a native surface build.
 * RTG generators also have thin waterline stone caps removed before the build starts.
 *
 * <p>The current blend and replacement flag belong to this call. Both previous thread-local values are
 * restored in finally, including when generation fails or another scope is already active. The replacement flag
 * includes the owning world's iceberg policy.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public class IcebergSurfaceScopeMixin {

    @WrapMethod(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V")
    private void rtg$surface(WorldGenRegion w, StructureManager structures, RandomState random, ChunkAccess chunk,
                             Operation<Void> original) {

        var generator = (ChunkGenerator) (Object) this;
        boolean active = GenerationProtection.active(generator);
        if (active) {
            WaterlineStoneCaps.remove(chunk, generator.getSeaLevel());
        }

        var blend = SurfaceBleed.create(w, generator, chunk);
        var previousRegion = SurfaceMaterial.REGION.get();
        var previousBlend = SurfaceBleed.CURRENT.get();
        var before = Icebergs.REPLACE_SURFACE.get();
        Icebergs.REPLACE_SURFACE.set(
            active && WorldGenerationPolicies.get(generator).features().suppressVanillaIcebergs());
        SurfaceBleed.CURRENT.set(blend);
        SurfaceMaterial.REGION.set(w);
        try {
            original.call(w, structures, random, chunk);
            if (GenerationIdentity.rtg(generator)) {
                SurfaceRuntime.paintExtensions(w, chunk, SurfaceRuntime.book(w, generator), blend);
            }
        }
        finally {
            if (previousRegion == null) {
                SurfaceMaterial.REGION.remove();
            }
            else {
                SurfaceMaterial.REGION.set(previousRegion);
            }

            if (previousBlend == null) {
                SurfaceBleed.CURRENT.remove();
            }
            else {
                SurfaceBleed.CURRENT.set(previousBlend);
            }

            if (before == null) {
                Icebergs.REPLACE_SURFACE.remove();
            }
            else {
                Icebergs.REPLACE_SURFACE.set(before);
            }
        }
    }

}
