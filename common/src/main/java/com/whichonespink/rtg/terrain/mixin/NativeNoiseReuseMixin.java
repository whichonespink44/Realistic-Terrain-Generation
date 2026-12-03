package com.whichonespink.rtg.terrain.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.terrain.sampling.NativeNoiseCache;

/**
 * Reuses native noise samples while an RTG nominal-height query has activated NativeNoiseCache.
 *
 * <p>The redirect sits inside Minecraft's NoiseHolder sampling method, so the hook itself isn't limited
 * to an RTG generator. Without an active table on the current thread, it calls the original noise function
 * directly. Inside the query scope, it looks up the noise instance and exact sample coordinates.
 *
 * <p>A cache miss still evaluates the original NormalNoise. The table's epoch is captured first so a
 * nested query that changes samplers can't publish the result into the wrong cache context.
 */
@Mixin(DensityFunction.NoiseHolder.class)
public class NativeNoiseReuseMixin {

    @Redirect(method = "getValue", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D"))
    private double rtg$reuse(NormalNoise noise, double x, double y, double z) {

        NativeNoiseCache.Table table = NativeNoiseCache.current();
        if (table == null) {
            return noise.getValue(x, y, z);
        }

        int slot = table.find(noise, x, y, z);
        if (slot >= 0) {
            return table.value(slot);
        }

        long epoch = table.epoch();
        double value = noise.getValue(x, y, z);
        table.put(slot, epoch, noise, x, y, z, value);
        return value;
    }
}
