package com.whichonespink.rtg.biome.placement;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomePlacementQueries.Point;
import com.whichonespink.rtg.biome.placement.cave.CavePlacement;
import com.whichonespink.rtg.biome.placement.cold.ColdPlacement;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.hotdry.HotDryPlacement;
import com.whichonespink.rtg.biome.placement.maritime.MaritimeVariants;
import com.whichonespink.rtg.biome.placement.tropical.TropicalPlacement;
import com.whichonespink.rtg.biome.placement.upland.UplandPlacement;
import com.whichonespink.rtg.biome.placement.volcanic.VolcanicPlacement;
import com.whichonespink.rtg.biome.placement.wetland.WetlandPlacement;
import com.whichonespink.rtg.biome.placement.woodland.WoodlandPlacement;
import com.whichonespink.rtg.compat.wilderwild.WilderWildBiomes;
import com.whichonespink.rtg.compat.wilderwild.WilderWildCaves;
import com.whichonespink.rtg.generation.RiverPassageQueries;
import com.whichonespink.rtg.terrain.TerrainMasks;

/**
 * Coordinates RTG's biome placement stages, from the initial geographic classification to regional refinements
 * and local variants. Coordinates passed to this pipeline are block coordinates.
 *
 * <p>Neighbour comparisons deliberately call earlier stages rather than the final selection. This keeps local
 * decisions from recursively depending on one another. Stage order and the choice of neighbour callback both
 * affect placement.
 *
 * <p>The stages share one set of placement definitions. Geographic probes are cached by BiomePlacementQueries,
 * while the biome source handles registry lookup and exclusions after this pipeline returns a candidate.
 */
public final class BiomePlacement {

    private final WoodlandPlacement woodland;
    private final UplandPlacement uplands;

    public BiomePlacement() {

        this(null);
    }

    public BiomePlacement(PlacementTrace trace) {

        this(PlacementDefinitions.baseline(), trace);
    }

    public BiomePlacement(PlacementDefinitions definitions, PlacementTrace trace) {

        this.definitions = definitions;
        initial = new InitialBiomeSelection(definitions);
        queries = new BiomePlacementQueries(initial);
        woodland = new WoodlandPlacement(definitions);
        uplands = new UplandPlacement(definitions, trace);
        wetlands = new WetlandPlacement(definitions, trace);
        hotDry = new HotDryPlacement(definitions);
        tropical = new TropicalPlacement(definitions);
        volcanic = new VolcanicPlacement(definitions);
        maritime = new MaritimeVariants(definitions);
        cold = new ColdPlacement(definitions);
        caves = new CavePlacement(definitions);
    }

    private final PlacementDefinitions definitions;
    private final InitialBiomeSelection initial;
    private final BiomePlacementQueries queries;
    private final BiomePlacementQueries.BankSelection bankSelection = this::beforeBank;

    private final HotDryPlacement hotDry;
    private final TropicalPlacement tropical;
    private final WetlandPlacement wetlands;
    private final VolcanicPlacement volcanic;
    private final MaritimeVariants maritime;
    private final ColdPlacement cold;
    private final CavePlacement caves;

    public double surfaceHeight(Climate.Sampler sampler, int x, int z) {

        return queries.surfaceHeight(sampler, x, z);
    }

    public boolean connectedShore(Climate.Sampler sampler, int x, int z) {

        return queries.shore(sampler, x, z, surfaceHeight(sampler, x, z)).coastal();
    }

    public BiomeChoice choose(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        boolean passage = RiverPassageQueries.freshwater(sampler, x, y, z, initial.COAST.seaLevel);
        BiomeChoice candidate;
        if (passage) {
            var point = queries.point(sampler, x, z);
            candidate = initial.channelContinuation(point.signals(), point.height());
        }
        else {
            candidate = chooseBeforeCold(sampler, x, y, z, arid);
        }

        var selected = cold.apply(sampler, x, z, candidate,
            (xx, zz) -> chooseBeforeCold(sampler, xx, 320, zz, arid));
        if (passage) {
            return selected;
        }

        if (WilderWildBiomes.cavesEnabled()) {
            var point = queries.point(sampler, x, z);
            var cave = WilderWildCaves.select(sampler, x, y, z, point.signals(), point.height(),
                initial.COAST.seaLevel, selected, definitions);
            if (cave != selected) {
                return cave;
            }
        }

        if (maritime.enabledBeach(selected)) {
            return maritime.beach(sampler, x, z, queries.point(sampler, x, z).signals(), selected);
        }

        if (volcanic.eligible(selected)) {
            var site = queries.point(sampler, x, z);
            return volcanic.apply(sampler, uplands, x, z, site.signals(), site.height(), selected);
        }

        if (caves.eligible(selected)) {
            return caves.apply(sampler, x, z, queries.point(sampler, x, z).signals(), selected);
        }

        return maritime.islandVariant(sampler, x, z, selected);
    }

    public BiomeChoice chooseBeforeCold(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        var result = beforeBank(sampler, x, y, z, arid);
        if (result.biome().equals("forest")) {
            Point centre = queries.point(sampler, x, z);
            if (centre.height() >= initial.COAST.seaLevel && centre.height() <= 95
                && TerrainMasks.mask("valleys", centre.signals()) > 0.4) {
                return riverFoot(sampler, x, z, centre, result, arid);
            }
        }

        return result;
    }

    private BiomeChoice beforeBank(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        var original = chooseOriginal(sampler, x, y, z, arid);
        if (original.family().equals("S") && queries.inlandChannel(sampler, x, z)) {
            Point centre = queries.point(sampler, x, z);
            return initial.channelContinuation(centre.signals(), centre.height());
        }

        var selected = wetlands.apply(sampler, x, z, original, (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid));
        if (selected != null) {
            return selected;
        }

        // A rejected wetland uses the same established land pipeline, with only wetland ownership disabled.
        return chooseLand(sampler, x, y, z, arid, !wetlands.BIOMES.contains(original.biome()));
    }

    public BiomeChoice chooseBeforeWetlands(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        return chooseLand(sampler, x, y, z, arid, true);
    }

    private BiomeChoice chooseLand(Climate.Sampler sampler, int x, int y, int z, boolean arid,
                                   boolean allowWetlands) {

        var original = chooseOriginal(sampler, x, y, z, arid, allowWetlands);
        var selected = tropical.apply(sampler, x, z, original, (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid));
        var result = selected != null ? selected : refineLand(sampler, x, z, arid, original);

        // Regional averages can overlook a narrow channel at a mountain's foot.
        if (queries.point(sampler, x, z).height() <= 70) {
            return result;
        }

        return uplands.continueMountain(sampler, x, z, result,
            (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid),
            (xx, zz) -> woodland.apply(sampler, xx, zz, chooseOriginal(sampler, xx, 320, zz, arid),
                (wx, wz) -> chooseOriginal(sampler, wx, 320, wz, arid)));
    }

    private BiomeChoice riverFoot(Climate.Sampler sampler, int x, int z, Point centre,
                                  BiomeChoice forest, boolean arid) {

        boolean open = queries.openBank(sampler, x, z, centre.height(), arid, bankSelection);
        if (open) {
            return new BiomeChoice("plains", "L", "Open riverbank below a steep mountain face");
        }

        return forest;
    }

    private BiomeChoice refineLand(Climate.Sampler sampler, int x, int z, boolean arid,
                                   BiomeChoice original) {

        if (hotDry.BIOMES.contains(original.biome())) {
            return hotDry.apply(sampler, x, z, original,
                (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid));
        }

        if (uplands.ELIGIBLE.contains(original.biome())) {
            return uplands.apply(sampler, x, z, original,
                (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid),
                (xx, zz) -> woodland.apply(sampler, xx, zz, chooseOriginal(sampler, xx, 320, zz, arid),
                    (wx, wz) -> chooseOriginal(sampler, wx, 320, wz, arid)));
        }

        return woodland.apply(sampler, x, z, original, (xx, zz) -> chooseOriginal(sampler, xx, 320, zz, arid));
    }

    /**
     * Initial selection before regional refinements, also used by neighbour probes and diagnostic replay.
     */
    public BiomeChoice chooseOriginal(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        return chooseOriginal(sampler, x, y, z, arid, true);
    }

    private BiomeChoice chooseOriginal(Climate.Sampler sampler, int x, int y, int z, boolean arid,
                                       boolean allowWetlands) {

        var point = queries.point(sampler, x, z);
        var s = point.signals();
        double height = point.height();
        boolean enclosed = queries.enclosedWetland(sampler, x, z, point);
        var shore = queries.shore(sampler, x, z, height);
        return initial.choose(s, height, y, arid, shore.coastal(), shore.steep(), allowWetlands, enclosed);
    }
}
