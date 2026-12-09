package com.whichonespink.rtg.client.lighting;

import com.mojang.blaze3d.vertex.QuadInstance;

import com.whichonespink.rtg.client.SnowLighting;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.block.state.BlockState;

import net.neoforged.neoforge.client.model.ao.EnhancedBlockModelLighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EnhancedBlockModelLighter.class)
public class NeoForgeSnowAmbientOcclusionMixin {

    @Inject(method = "prepareQuadAmbientOcclusion", at = @At("RETURN"), require = 1)
    private void removeSnowAmbientOcclusion(BlockAndTintGetter level, BlockState state, BlockPos position,
                                            BakedQuad quad, QuadInstance output, CallbackInfo callback) {

        if (!SnowLighting.applies(state)) {
            return;
        }

        // Keep interpolated light coordinates; remove only the AO colour multiplier.
        CardinalLighting lighting = level.cardinalLighting();
        float brightness = lighting.up();
        if (quad.materialInfo().shade()) {
            brightness = lighting.byFace(quad.direction());
        }

        output.setColor(ARGB.gray(brightness));
    }
}
