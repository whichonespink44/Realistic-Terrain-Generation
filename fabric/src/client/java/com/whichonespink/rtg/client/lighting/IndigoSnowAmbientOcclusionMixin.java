package com.whichonespink.rtg.client.lighting;

import com.whichonespink.rtg.client.SnowLighting;

import net.fabricmc.fabric.impl.client.indigo.renderer.aocalc.AoCalculator;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.QuadViewImpl;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AoCalculator.class)
public class IndigoSnowAmbientOcclusionMixin {

    @Shadow
    private BlockState state;
    @Shadow
    private BlockAndTintGetter level;
    @Shadow
    @Final
    public float[] ao;

    @Inject(method = "compute", at = @At("RETURN"), require = 1)
    private void removeSnowAmbientOcclusion(QuadViewImpl quad, boolean vanillaShade, CallbackInfo callback) {

        if (!SnowLighting.applies(state)) {
            return;
        }

        float brightness = level.cardinalLighting().up();
        if (quad.diffuseShade()) {
            brightness = level.cardinalLighting().byFace(quad.lightFace());
        }

        // Preserve the independently calculated sky and block light values.
        for (int i = 0; i < ao.length; i++) {
            ao[i] = brightness;
        }
    }
}
