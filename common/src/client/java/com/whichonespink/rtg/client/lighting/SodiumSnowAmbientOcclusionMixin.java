package com.whichonespink.rtg.client.lighting;

import com.whichonespink.rtg.client.SnowLighting;

import net.caffeinemc.mods.sodium.client.model.light.data.LightDataAccess;
import net.caffeinemc.mods.sodium.client.model.light.data.QuadLightData;
import net.caffeinemc.mods.sodium.client.model.light.smooth.SmoothLightPipeline;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SmoothLightPipeline.class)
public class SodiumSnowAmbientOcclusionMixin {

    @Shadow
    @Final
    private LightDataAccess lightCache;

    @Inject(method = "calculate", at = @At("RETURN"), require = 1)
    private void removeSnowAmbientOcclusion(ModelQuadView quad, BlockPos position, QuadLightData output,
                                            Direction cullFace, Direction lightFace, boolean shade, boolean enhanced,
                                            CallbackInfo callback) {

        if (!SnowLighting.enabled) {
            return;
        }

        BlockState state = lightCache.getLevel().getBlockState(position);
        if (!SnowLighting.applies(state)) {
            return;
        }

        CardinalLighting lighting = lightCache.getLevel().cardinalLighting();
        float brightness = lighting.up();
        if (shade) {
            brightness = lighting.byFace(lightFace);
        }

        // Leave Sodium's interpolated sky and block light coordinates untouched.
        for (int i = 0; i < output.br.length; i++) {
            output.br[i] = brightness;
        }
    }
}
