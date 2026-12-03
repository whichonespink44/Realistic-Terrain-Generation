package com.whichonespink.rtg.generation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Records the dimension while ChunkGenerator creates natural structure starts.
 * StructurePlacementPolicy uses it to distinguish overworld generation from direct structure calls.
 *
 * <p>The closeable scope restores its previous value even if generation throws. Commands that invoke
 * Structure.generate directly don't acquire this scope and retain native placement behaviour.
 */
@Mixin(ChunkGenerator.class)
public abstract class StructurePolicyScopeMixin {

    @WrapMethod(method = "createStructures")
    private void rtg$naturalStructures(RegistryAccess registry, ChunkGeneratorStructureState state,
                                       StructureManager manager, ChunkAccess chunk, StructureTemplateManager templates,
                                       ResourceKey<Level> dimension, Operation<Void> original) {

        // Commands call Structure.generate directly and must retain native placement behaviour.
        try (var ignored = GenerationProtection.structures(dimension)) {
            original.call(registry, state, manager, chunk, templates, dimension);
        }
    }
}
