package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;

/**
 * Exposes the level associated with a StructureManager for trail-ruin terrain filtering.
 * The caller accepts a worldgen region or server level to resolve the generator.
 *
 * <p>This only reads the existing reference. It doesn't create a level or change structure data.
 */
@Mixin(StructureManager.class)
public interface StructureManagerAccessor {

    @Accessor("level")
    LevelAccessor rtg$level();
}
