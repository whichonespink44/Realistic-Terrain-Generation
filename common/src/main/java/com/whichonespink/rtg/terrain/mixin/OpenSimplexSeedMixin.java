package com.whichonespink.rtg.terrain.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.generation.noise.ResolvedNoiseSettings;
import com.whichonespink.rtg.surface.SurfaceSeed;
import com.whichonespink.rtg.terrain.noise.OpenSimplexDensity;

/**
 * Binds RTG's custom noise functions to the seed of each new RandomState.
 *
 * <p>The router is bound before Minecraft creates its climate sampler. OpenSimplexDensity handles the
 * custom simplex, dune and river functions reached by that binding pass. Each seeded function belongs
 * to that router rather than relying on a mutable global world seed.
 *
 * <p>The create hook also uses the resolved noise lookup attached to the generator settings when one
 * is available. Otherwise it keeps the supplied lookup. These hooks serve both world generation and
 * isolated terrain sampling, including Workbench previews.
 */
@Mixin(RandomState.class)
public abstract class OpenSimplexSeedMixin implements SurfaceSeed {

    @Unique
    private long rtg$worldSeed;

    @Override
    public long rtg$surfaceSeed() {

        return rtg$worldSeed;
    }

    @ModifyVariable(method = "create(Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;Lnet/minecraft/core/HolderGetter;J)Lnet/minecraft/world/level/levelgen/RandomState;", at = @At("HEAD"), argsOnly = true)
    private static HolderGetter<NormalNoise.NoiseParameters> rtg$resolvedNoiseLookup(
        HolderGetter<NormalNoise.NoiseParameters> original, NoiseGeneratorSettings settings,
        HolderGetter<NormalNoise.NoiseParameters> supplied, long seed) {

        var resolved = ((ResolvedNoiseSettings) (Object) settings).rtg$resolvedNoises();
        return resolved == null ? original : resolved;
    }

    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;noiseRouter()Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private NoiseRouter rtg$seedOpenSimplex(NoiseRouter router, NoiseGeneratorSettings settings,
                                            HolderGetter<NormalNoise.NoiseParameters> noises, long seed) {

        rtg$worldSeed = seed;
        return OpenSimplexDensity.bind(router, seed);
    }
}
