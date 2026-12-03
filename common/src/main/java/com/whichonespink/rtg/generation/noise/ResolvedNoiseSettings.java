package com.whichonespink.rtg.generation.noise;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * Attaches a compiled noise-parameter lookup to a generator's noise settings.
 * Definition binding supplies it, and random-state preparation reads it when resolving the authored graph.
 *
 * <p>A missing attachment lets preparation use its original lookup. The mixin implementation stores the
 * attachment on the settings instance and rejects replacement once a non-null lookup has been installed.
 */
public interface ResolvedNoiseSettings {

    HolderGetter<NormalNoise.NoiseParameters> rtg$resolvedNoises();

    void rtg$resolvedNoises(HolderGetter<NormalNoise.NoiseParameters> noises);
}
