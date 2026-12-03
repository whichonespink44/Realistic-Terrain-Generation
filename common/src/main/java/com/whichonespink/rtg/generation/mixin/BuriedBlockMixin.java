package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.generation.protection.BuriedPlacement;

/**
 * Applies the current BuriedPlacement policy to WorldGenRegion block writes.
 * Rejected positions return false before the native write. Successful writes report retained content.
 *
 * <p>The buried structure and sulfur hooks install the scope. Outside it, writes use the original path.
 * Retained content and clipped material together determine whether a later marker is eligible.
 */
@Mixin(WorldGenRegion.class)
public abstract class BuriedBlockMixin {

    @Inject(method = "setBlock", at = @At("HEAD"), cancellable = true)
    private void rtg$surfaceSkin(BlockPos pos, BlockState state, int flags, int depth,
                                 CallbackInfoReturnable<Boolean> callback) {

        var scope = BuriedPlacement.current();
        if (scope != null && !scope.allows(pos, state)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "setBlock", at = @At("RETURN"))
    private void rtg$retained(BlockPos pos, BlockState state, int flags, int depth,
                              CallbackInfoReturnable<Boolean> callback) {

        var scope = BuriedPlacement.current();
        if (scope != null && callback.getReturnValueZ()) {
            scope.retained(state);
        }
    }
}
