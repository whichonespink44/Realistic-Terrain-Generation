package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import com.whichonespink.rtg.generation.SurfaceWaterAquifer;
import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Installs SurfaceWaterAquifer after a NoiseChunk constructs its native aquifer.
 * Aquifers must be enabled and the sampler's weirdness function must carry the RiverRouting marker.
 *
 * <p>The existing aquifer remains the delegate for unmodified decisions. The river-column-cache diagnostic
 * switch is captured once for this NoiseChunk, so changing it later doesn't alter an existing wrapper.
 * Unmarked density graphs retain their native aquifer.
 */
@Mixin(NoiseChunk.class)
public abstract class RiverAquiferMixin {

    @Shadow
    @Final
    @Mutable
    private Aquifer aquifer;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void rtg$surfaceWater(int cells, RandomState random, int x, int z,
                                  NoiseSettings noise, DensityFunctions.BeardifierOrMarker beard,
                                  NoiseGeneratorSettings settings, Aquifer.FluidPicker fluids,
                                  Blender blender, CallbackInfo callback) {

        // RiverRouting marks the authored RTG graph. Ordinary vanilla worlds are untouched.
        var routing = RiverRouting.find(random.sampler().weirdness());
        if (!settings.aquifersEnabled() || routing == null) {
            return;
        }

        Aquifer nativeAquifer = aquifer;

        // Internal parity-test switch, captured once for this NoiseChunk.
        boolean cacheColumns = !Boolean.getBoolean("rtg.disableRiverColumnCache");
        aquifer = new SurfaceWaterAquifer(nativeAquifer, random, settings, fluids, routing, cacheColumns);
    }
}
