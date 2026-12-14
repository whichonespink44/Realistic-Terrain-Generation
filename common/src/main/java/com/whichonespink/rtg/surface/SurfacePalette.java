package com.whichonespink.rtg.surface;

import java.util.List;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Selects a material inside an accepted mix without changing its boundary or filler.
 */
public record SurfacePalette(int primaryWeight, double scale, List<Entry> alternatives) {

    public static final int MAX_ALTERNATIVES = 15;
    private static final long SALT = 0x50414c45545445L;

    // Empirical OpenSimplex2S CDF at intervals of 0.05. Mirror the negative half.
    private static final double[] CDF = {
        .5, .53754, .57572, .61263, .64783, .68434, .71921, .75533, .79278, .83094, .86884,
        .89953, .92475, .94523, .96177, .97501, .98548, .99319, .99783, .99966, 1
    };

    public SurfacePalette {

        checkWeight(primaryWeight);
        alternatives = List.copyOf(alternatives);
        if (alternatives.isEmpty() || alternatives.size() > MAX_ALTERNATIVES
            || !Double.isFinite(scale) || scale < 1 || scale > 256) {
            throw new IllegalArgumentException("Invalid surface palette");
        }
    }

    public record Entry(String block, int weight) {

        public Entry {

            Identifier.parse(block);
            checkWeight(weight);
        }
    }

    private static void checkWeight(int weight) {

        if (weight < 1 || weight > 100) {
            throw new IllegalArgumentException("Material weights must be between 1 and 100");
        }
    }

    String choose(long seed, String id, String primary, int x, int z) {

        long field = GenerationSeed.derive(seed, id, 0, 0) ^ SALT;
        double sample = OpenSimplex2S.noise2(field, x / scale, z / scale);
        double index = Math.min(Math.abs(sample) * 20, CDF.length - 1);
        int lower = Math.min((int) index, CDF.length - 2);
        double share = CDF[lower] + (index - lower) * (CDF[lower + 1] - CDF[lower]);
        if (sample < 0) {
            share = 1 - share;
        }

        int total = primaryWeight;
        for (int i = 0; i < alternatives.size(); i++) {
            total += alternatives.get(i).weight();
        }

        double target = share * total;
        if (target < primaryWeight) {
            return primary;
        }

        int boundary = primaryWeight;
        for (int i = 0; i < alternatives.size(); i++) {
            Entry entry = alternatives.get(i);
            boundary += entry.weight();
            if (target < boundary) {
                return entry.block();
            }
        }

        return alternatives.getLast().block();
    }
}
