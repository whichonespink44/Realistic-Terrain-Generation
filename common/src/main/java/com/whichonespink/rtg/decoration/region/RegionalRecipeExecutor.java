package com.whichonespink.rtg.decoration.region;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.region.BiomeRegions;

/**
 * Runs only recipes that can contribute anchors to this chunk's decoration pass.
 */
public final class RegionalRecipeExecutor {

    public static void execute(ChunkDecorationContext frame, String biome, BiomeRecipe recipe) {

        // Shared recipes keep their original seed even when regions differ only in other settings.
        if (!hasActiveOverride(frame, biome, recipe)) {
            for (var brush : recipe.brushes()) {
                BrushExecutor.execute(frame, biome, brush, frame.sites);
            }

            return;
        }

        var variants = frame.regions.eligible(biome);
        if (variants.size() == 1) {
            for (var brush : recipe.brushesFor(variants.getFirst().id())) {
                BrushExecutor.execute(frame, biome, brush, frame.sites);
            }

            return;
        }

        double biomeSize = 1;
        var source = frame.level.getLevel().getChunkSource().getGenerator().getBiomeSource();
        if (source instanceof RtgBiomeSource rtg && rtg.creation() != null) {
            biomeSize = rtg.creation().biomeRegionSize();
        }

        var regions = new BiomeRegions(frame.level.getSeed(), biome,
            frame.generationPolicies.regionalBiomes().geometry(biome, biomeSize), variants);
        double centerX = frame.origin.getX() + 7.5;
        double centerZ = frame.origin.getZ() + 7.5;
        double radius = Math.hypot(7.5, 7.5);
        for (var site : frame.sites) {
            radius = Math.max(radius, Math.hypot(site.pos().getX() - centerX, site.pos().getZ() - centerZ));
        }

        int reach = 0;
        for (var variant : variants) {
            for (var brush : recipe.brushesFor(variant.id())) {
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

            for (var brush : recipe.brushesFor(variant.id())) {
                var placement = new RegionalPlacement(regions, frame.level.getSeed(), biome, variant.id(), brush.id());
                BrushExecutor.execute(frame, biome, brush, frame.sites, placement);
            }
        }
    }

    private static boolean hasActiveOverride(ChunkDecorationContext frame, String biome, BiomeRecipe recipe) {

        if (recipe.variants().isEmpty()) {
            return false;
        }

        for (var definition : frame.regions.variants(biome)) {
            var saved = recipe.savedVariant(definition.id());
            if (definition.weight() > 0 && saved != null && !saved.inherit()) {
                return true;
            }
        }

        return false;
    }
}
