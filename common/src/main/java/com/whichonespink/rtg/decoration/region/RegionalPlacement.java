package com.whichonespink.rtg.decoration.region;

import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.region.BiomeRegions;

/**
 * Candidate thinning uses a separate stream and never consumes a brush's shape randomness.
 */
public final class RegionalPlacement {

    private final BiomeRegions regions;
    private final String variant;
    private final long seed;

    public RegionalPlacement(BiomeRegions regions, long worldSeed, String biome, String variant, String brush) {

        this.regions = regions;
        this.variant = variant;
        String identity = biome.length() + ":" + biome + variant.length() + ":" + variant + brush.length() + ":" + brush;
        seed = GenerationSeed.derive(worldSeed, identity, 0, 0);
    }

    public long seed(String purpose, int x, int z) {

        return GenerationSeed.derive(seed, purpose, x, z);
    }

    public boolean accepts(int x, int z, int opportunity) {

        if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000) {
            return false;
        }

        double weight = regions.sample(x, z).weight(variant);
        if (weight <= 0) {
            return false;
        }

        if (weight >= 1) {
            return true;
        }

        long draw = seed("regional-acceptance/" + opportunity, x, z);
        return (draw >>> 11) * 0x1.0p-53 < weight;
    }
}
