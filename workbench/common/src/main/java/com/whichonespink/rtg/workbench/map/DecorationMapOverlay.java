package com.whichonespink.rtg.workbench.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.config.DecorationRegionSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.region.DecorationRegions;
import com.whichonespink.rtg.decoration.region.RegionVariant;

/**
 * A bounded selected-biome view of the generation sampler, independent of editor drafts.
 */
public final class DecorationMapOverlay {

    private final DecorationRegions regions;
    private final String biome;
    private final List<DecorationVariant> variants;
    private static final int[] COLOURS = {0xFF56B4E9, 0xFFE69F00, 0xFF009E73, 0xFFCC79A7,
        0xFFF0E442, 0xFFD55E00, 0xFF0072B2, 0xFFB8E186, 0xFFDD8C3C, 0xFFBEAED4};

    public DecorationMapOverlay(long seed, String biome, BiomeRecipe recipe, DecorationRegionSettings settings,
                                double biomeSize) {

        this.biome = BiomeIds.canonical(biome);
        var sorted = new ArrayList<>(recipe.variants());
        sorted.sort(Comparator.comparing(DecorationVariant::id));
        variants = List.copyOf(sorted);
        var identities = new ArrayList<RegionVariant>();
        for (var variant : variants) {
            identities.add(variant.region());
        }

        regions = new DecorationRegions(seed, this.biome, settings.geometry(this.biome, biomeSize), identities);
    }

    public boolean matches(String id) {

        return biome.equals(BiomeIds.canonical(id));
    }

    public List<DecorationVariant> variants() {

        return variants;
    }

    public int colour(String id) {

        for (int i = 0; i < variants.size(); i++) {
            if (variants.get(i).id().equals(id)) {
                return COLOURS[i % COLOURS.length];
            }
        }

        return 0xFF777777;
    }

    public DecorationRegions.Sample sample(int x, int z) {

        return regions.sample(x, z);
    }

    public int colour(int x, int z, int pixelX, int pixelZ) {

        var sample = sample(x, z);
        double red = 0, green = 0, blue = 0;
        for (var entry : sample.weights().entrySet()) {
            int colour = colour(entry.getKey());
            red += ((colour >> 16) & 255) * entry.getValue();
            green += ((colour >> 8) & 255) * entry.getValue();
            blue += (colour & 255) * entry.getValue();
        }

        if (sample.weights().size() > 1 && Math.floorMod(pixelX + pixelZ, 6) < 2) {
            red *= .45;
            green *= .45;
            blue *= .45;
        }

        return 0xFF000000 | ((int) red << 16) | ((int) green << 8) | (int) blue;
    }

    public String describe(int x, int z) {

        var sample = sample(x, z);
        var text = new StringBuilder();
        for (var variant : variants) {
            double weight = sample.weight(variant.id());
            if (weight > 0) {
                if (!text.isEmpty()) {
                    text.append(" | ");
                }

                text.append(variant.name()).append(' ').append(String.format(Locale.ROOT, "%.1f%%", weight * 100));
            }
        }

        return text.toString();
    }
}
