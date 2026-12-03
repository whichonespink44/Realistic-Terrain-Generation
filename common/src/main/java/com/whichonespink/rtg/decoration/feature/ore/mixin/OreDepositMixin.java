package com.whichonespink.rtg.decoration.feature.ore.mixin;

import java.util.function.Function;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;

import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;

/**
 * Adds RTG deposit restrictions after vanilla's ore eligibility check succeeds.
 * Running at the return point preserves vanilla's checks and random consumption. This hook can reject
 * an accepted candidate, but it can't make a rejected native candidate eligible.
 */
@Mixin(OreFeature.class)
public abstract class OreDepositMixin {

    // RETURN preserves the native eligibility check and its random consumption.
    @Inject(method = "canPlaceOre", at = @At("RETURN"), cancellable = true)
    private static void rtg$deposit(BlockState state, Function<BlockPos, BlockState> blocks, RandomSource random,
                                    OreConfiguration config, OreConfiguration.TargetBlockState target, BlockPos.MutableBlockPos pos,
                                    CallbackInfoReturnable<Boolean> cir) {

        if (cir.getReturnValue() && !OreDeposits.allowed(pos)) {
            cir.setReturnValue(false);
        }
    }
}
