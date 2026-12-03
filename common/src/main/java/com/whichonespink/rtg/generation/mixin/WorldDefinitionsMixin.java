package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.definition.WorldDefinitions;

/**
 * Binds RTG world definitions at the start of MinecraftServer.createLevels.
 * This gives definition resolution a chance to attach compiled settings and biome-source data before
 * level construction uses them.
 *
 * <p>WorldDefinitions owns eligibility, resource resolution and binding. The hook only supplies the
 * startup timing and doesn't catch failures or substitute a different set of definitions.
 */
@Mixin(MinecraftServer.class)
public abstract class WorldDefinitionsMixin {

    @Inject(method = "createLevels", at = @At("HEAD"))
    private void rtg$bindDefinitions(CallbackInfo callback) {

        WorldDefinitions.bind((MinecraftServer) (Object) this);
    }
}
