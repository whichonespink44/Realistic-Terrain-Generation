package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Fixes the part where `getChunk()` crashes anyway, even when it's asked not to.
 */
@Mixin(WorldGenRegion.class)
public class FarBiomeLookupFixMixin {

    @Inject(
            method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At(value = "INVOKE", target = "Ljava/lang/IllegalStateException;<init>(Ljava/lang/String;)V"),
            cancellable = true
    )
    public void reimplementCheck(
        int x, int z, ChunkStatus targetStatus, boolean crashOnFailure,
        CallbackInfoReturnable<ChunkAccess> callbackInfoReturnable
    ) {
        if (!crashOnFailure) {
            callbackInfoReturnable.setReturnValue(null);
        }
    }

}
