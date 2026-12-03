package com.whichonespink.rtg.generation.mixin;

import java.util.function.Function;

import org.apache.commons.lang3.mutable.MutableBoolean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.WorldCarver;

import com.whichonespink.rtg.generation.protection.CarvingProtection;

/**
 * Skips native carveBlock calls when the carving context marks the target position as protected.
 * CarvingProtection makes the decision before the method's block-changing work runs.
 *
 * <p>Returning false leaves the original carveBlock body unexecuted. This hook doesn't change the outer
 * carver traversal or its carving-mask logic, and it doesn't intercept noise-cave generation.
 */
@Mixin(WorldCarver.class)
public abstract class CarverRoofMixin {

    @Inject(method = "carveBlock", at = @At("HEAD"), cancellable = true)
    private void rtg$roof(CarvingContext context, CarverConfiguration config, ChunkAccess chunk,
                          Function<BlockPos, Holder<Biome>> biomes, CarvingMask mask,
                          BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos below, Aquifer aquifer,
                          MutableBoolean surface, CallbackInfoReturnable<Boolean> cir) {

        if (((CarvingProtection) context).rtg$protect(pos.getX(), pos.getY(), pos.getZ(),
            (Object) this instanceof CanyonWorldCarver)) {
            cir.setReturnValue(false);
        }
    }
}
