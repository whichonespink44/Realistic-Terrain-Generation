package com.whichonespink.rtg.generation.noise;

import com.whichonespink.rtg.terrain.noise.OpenSimplexDensity;

/**
 * Holds seeded regional noise fields used by biome selection.
 *
 * <p>Openness, species and maturity use separate salts with the same two-octave noise settings.
 * Woodland selection is their main role, but other placement rules also use them for regional variation.
 * They don't directly shape terrain.
 *
 * <p>RiverRouting carries these runtime fields after seed binding. They're rebuilt from the world seed
 * rather than serialized into world settings.
 */
public record WoodlandFields(OpenSimplexDensity openness, OpenSimplexDensity species, OpenSimplexDensity maturity) {

    public static WoodlandFields seeded(long seed) {

        return new WoodlandFields(field(seed, 0x574f4f444f50454eL), field(seed, 0x574f4f4453504543L), field(seed, 0x574f4f444d415455L));
    }

    private static OpenSimplexDensity field(long seed, long salt) {

        return new OpenSimplexDensity(2200, 2, salt, 0, .25).seeded(seed);
    }
}
