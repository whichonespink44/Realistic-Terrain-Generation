package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.levelgen.SurfaceSystem;

import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;

/**
 * Suppresses vanilla's frozen-ocean surface extension when the iceberg policy requests it.
 * IcebergSurfaceScopeMixin supplies the thread-local flag that limits cancellation to complete-mode RTG
 * surface builds. Outside that scope, or with suppression disabled, the original extension runs.
 */
@Mixin(SurfaceSystem.class)
public class IcebergSurfaceMixin {

    @Inject(method = "frozenOceanExtension", at = @At("HEAD"), cancellable = true)
    private void rtg$icebergs(CallbackInfo callback) {

        if (Boolean.TRUE.equals(Icebergs.REPLACE_SURFACE.get())) {
            callback.cancel();
        }
    }
}
