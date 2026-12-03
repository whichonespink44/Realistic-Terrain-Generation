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

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.noise.StructureHeightCache;

/**
 * Scopes structure height caching to one RTG createStructures call.
 *
 * <p>The try-with-resources scope restores any enclosing cache even if structure generation fails.
 * Other biome sources and the height-cache diagnostic opt-out keep the original call unchanged.
 */
@Mixin(ChunkGenerator.class)
public abstract class StructureHeightScopeMixin {

    @WrapMethod(method = "createStructures")
    private void rtg$structureHeights(RegistryAccess registry, ChunkGeneratorStructureState state,
                                      StructureManager manager, ChunkAccess chunk, StructureTemplateManager templates,
                                      ResourceKey<Level> dimension,
                                      Operation<Void> original) {

        ChunkGenerator generator = (ChunkGenerator) (Object) this;
        if (!(generator.getBiomeSource() instanceof RtgBiomeSource)
            || Boolean.getBoolean("rtg.disableStructureHeightCache")) {
            original.call(registry, state, manager, chunk, templates, dimension);
            return;
        }

        try (StructureHeightCache ignored = StructureHeightCache.open()) {
            original.call(registry, state, manager, chunk, templates, dimension);
        }
    }
}
