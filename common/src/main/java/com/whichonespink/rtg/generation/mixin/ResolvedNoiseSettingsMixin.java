package com.whichonespink.rtg.generation.mixin;

import com.whichonespink.rtg.generation.noise.ResolvedNoiseSettings;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Stores the compiled noise-parameter lookup on the NoiseGeneratorSettings instance that owns its graph.
 * It implements ResolvedNoiseSettings without changing the settings' serialized fields.
 *
 * <p>The lookup starts absent. Once a non-null value is installed, another assignment throws rather than
 * silently replacing the graph's noise dependencies. Random-state preparation reads this attachment when
 * choosing its parameter lookup.
 */
@Mixin(NoiseGeneratorSettings.class)
public abstract class ResolvedNoiseSettingsMixin implements ResolvedNoiseSettings {

    @Unique
    private HolderGetter<NormalNoise.NoiseParameters> rtg$noises;

    @Override
    public HolderGetter<NormalNoise.NoiseParameters> rtg$resolvedNoises() {

        return rtg$noises;
    }

    @Override
    public void rtg$resolvedNoises(HolderGetter<NormalNoise.NoiseParameters> noises) {

        if (rtg$noises != null) {
            throw new IllegalStateException("Resolved noise settings already installed");
        }

        rtg$noises = noises;
    }
}
