package com.whichonespink.rtg.config.creation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

/**
 * Allows RTG world re-creation to restore the creation context and preset label directly.
 *
 * <p>WorldCreationMixin uses these setters together instead of the normal preset-selection path, which would
 * rebuild dimensions. This keeps the existing world's custom settings while showing the Default world type.
 */
@Mixin(WorldCreationUiState.class)
public interface WorldCreationStateAccessor {

    @Accessor("worldType")
    void rtg$worldType(WorldCreationUiState.WorldTypeEntry value);

    @Accessor("settings")
    void rtg$settings(WorldCreationContext value);
}
