package com.whichonespink.rtg.decoration.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.WorldgenRandom;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.DecorationEngine;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverage;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Connects RTG surface painting and recipe execution to the native decoration pass.
 *
 * <p>For RTG generators, it paints the initial surfaces and installs a chunk context around native
 * decoration. Feature-seed calls notify DecorationEngine of stage transitions without changing their
 * seed arguments. Any remaining brush phases run after the native pass returns.
 *
 * <p>The enclosing context is restored even on failure. Snow painting runs after successful decoration,
 * outside that context. Non-RTG generators keep the original call.
 */
@Mixin(ChunkGenerator.class)
public class DecorationGeneratorMixin {

    @WrapMethod(method = "applyBiomeDecoration")
    private void rtg$recipe(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, Operation<Void> original) {

        if (!GenerationIdentity.rtg((ChunkGenerator) (Object) this)) {
            original.call(level, chunk, structures);
            return;
        }

        com.whichonespink.rtg.surface.SurfaceRuntime.paint(level, chunk.getPos().getWorldPosition(), com.whichonespink.rtg.surface.SurfaceRuntime.book(level, (ChunkGenerator) (Object) this));
        var book = RecipeRegistry.book(level, (ChunkGenerator) (Object) this);
        var previous = ChunkDecorationContext.CURRENT.get();
        var frame = new ChunkDecorationContext(book, level, chunk.getPos().getWorldPosition());
        frame.structures = structures;
        ChunkDecorationContext.CURRENT.set(frame);
        try {
            original.call(level, chunk, structures);
            DecorationEngine.decorate(frame);
            SnowCoverage.finish(frame, chunk, structures);
        }
        finally {
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        com.whichonespink.rtg.surface.SnowSurfacePainter.paint(level, chunk, structures, (ChunkGenerator) (Object) this);
    }

    @WrapOperation(method = "applyBiomeDecoration", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldgenRandom;setFeatureSeed(JII)V"))
    private void rtg$stage(WorldgenRandom random, long seed, int index, int stage, Operation<Void> original) {

        DecorationEngine.stage(stage);
        original.call(random, seed, index, stage);
    }
}
