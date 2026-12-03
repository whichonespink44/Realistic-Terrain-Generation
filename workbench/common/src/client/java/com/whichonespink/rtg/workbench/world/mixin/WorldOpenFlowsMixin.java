package com.whichonespink.rtg.workbench.world.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;

/**
 * Skips vanilla's experimental-settings backup prompt while Workbench is installed.
 *
 * <p>The hook applies to world opening generally, not just Workbench regeneration.
 * Old customised-world conversion prompts still follow vanilla's flow.</p>
 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {

    @Inject(method = "askForBackup", at = @At("HEAD"), cancellable = true)
    private void rtg$reopen(LevelStorageAccess access, boolean oldCustomized, Runnable proceed, Runnable cancel, CallbackInfo ci) {

        if (!oldCustomized) {
            ci.cancel();
            proceed.run();
        }
    }
}
