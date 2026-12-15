package com.whichonespink.rtg.decoration.region;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;

/**
 * Runs only recipes that can contribute anchors to this chunk's decoration pass.
 */
public final class RegionalRecipeExecutor {

    public static List<DecorationVariant> eligible(BiomeRecipe recipe) {

        var enabled = new ArrayList<DecorationVariant>();
        for (var variant : recipe.variants()) {
            if (variant.weight() > 0) {
                enabled.add(variant);
            }
        }

        enabled.sort(Comparator.comparing(DecorationVariant::id));
        return List.copyOf(enabled);
    }

    public static void execute(ChunkDecorationContext frame, String biome, BiomeRecipe recipe) {

        if (!recipe.hasExplicitVariants()) {
            for (var brush : recipe.brushes()) {
                BrushExecutor.execute(frame, biome, brush, frame.sites);
            }

            return;
        }

        var variants = eligible(recipe);
        if (variants.size() == 1) {
            for (var brush : variants.getFirst().brushes()) {
                BrushExecutor.execute(frame, biome, brush, frame.sites);
            }

            return;
        }

        double biomeSize = 1;
        var source = frame.level.getLevel().getChunkSource().getGenerator().getBiomeSource();
        if (source instanceof RtgBiomeSource rtg && rtg.creation() != null) {
            biomeSize = rtg.creation().biomeRegionSize();
        }

        var identities = new ArrayList<RegionVariant>();
        for (var variant : variants) {
            identities.add(variant.region());
        }

        var regions = new DecorationRegions(frame.level.getSeed(), biome,
            frame.generationPolicies.regionalDecoration().geometry(biome, biomeSize), identities);
        double centerX = frame.origin.getX() + 7.5;
        double centerZ = frame.origin.getZ() + 7.5;
        double radius = Math.hypot(7.5, 7.5);
        for (var site : frame.sites) {
            radius = Math.max(radius, Math.hypot(site.pos().getX() - centerX, site.pos().getZ() - centerZ));
        }

        int reach = 0;
        for (var variant : variants) {
            for (var brush : variant.brushes()) {
                if (brush.enabled()) {
                    reach = Math.max(reach, BrushExecutor.anchorReach(brush));
                }
            }
        }

        var local = regions.contributors(centerX, centerZ, radius + Math.sqrt(2) * reach);
        for (var variant : variants) {
            if (!local.contains(variant.id())) {
                continue;
            }

            for (var brush : variant.brushes()) {
                var placement = new RegionalPlacement(regions, frame.level.getSeed(), biome, variant.id(), brush.id());
                BrushExecutor.execute(frame, biome, brush, frame.sites, placement);
            }
        }
    }
}
