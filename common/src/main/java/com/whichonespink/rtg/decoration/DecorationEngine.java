package com.whichonespink.rtg.decoration;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;


import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.helper.RiverTunnelLighting;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.surface.water.CoastalSurfacePainter;
import com.whichonespink.rtg.surface.water.RiverTunnelSurfacePainter;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter.BankSite;

/**
 * Coordinates recipe brushes around the native decoration stages.
 *
 * <p>The first phase prepares coastal and water surfaces before running recipes that precede vanilla
 * vegetation. Recipes with vanillaFirst run in the second phase. Stage notifications trigger these phases,
 * and the final decorate call handles any phase that wasn't reached through native feature calls.
 *
 * <p>Each phase runs at most once per ChunkDecorationContext. Biomes are visited in sorted id order and
 * brushes retain their recipe order. BrushExecutor owns individual brush attempts and random streams.
 */
public final class DecorationEngine {

    public static void stage(int stage) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null) {
            return;
        }

        frame.stage = stage;
        if (stage >= 9) {
            decoratePhase(frame, false);
        }

        if (stage >= 10) {
            decoratePhase(frame, true);
        }
    }

    private static void prepareSurface(ChunkDecorationContext frame) {

        // Surface preparation remains before vegetation regardless of brush order.
        CoastalSurfacePainter.paint(frame.level, frame.origin);
        frame.sites = WaterSurfacePainter.paint(frame.level, frame.origin,
            SurfaceRuntime.book(frame.level,
                frame.level.getLevel().getChunkSource().getGenerator()).water());
        RiverTunnelSurfacePainter.paint(frame.level);
        var banks = new HashMap<Long, BankSite>();
        for (var site : frame.sites) {
            banks.put(BrushPlacementRules.columnKey(site.pos()), site);
        }

        frame.banks = Map.copyOf(banks);
    }

    public static void decorate(ChunkDecorationContext frame) {

        decoratePhase(frame, false);
        decoratePhase(frame, true);
    }

    private static void decoratePhase(ChunkDecorationContext frame, boolean afterVanilla) {

        if (afterVanilla ? frame.decoratedAfter : frame.decorated) {
            return;
        }

        if (afterVanilla) {
            frame.decoratedAfter = true;
        }
        else {
            frame.decorated = true;
        }

        if (frame.book.biomes().isEmpty() && !SurfaceRuntime.book(frame.level,
            frame.level.getLevel().getChunkSource().getGenerator()).water().active()) {
            return;
        }

        if (!afterVanilla) {
            prepareSurface(frame);
        }

        var sites = frame.sites;
        for (var biome : new TreeMap<>(frame.book.biomes()).entrySet()) {
            if (biome.getValue().vanillaFirst() != afterVanilla) {
                continue;
            }

            for (var brush : biome.getValue().brushes()) {
                BrushExecutor.execute(frame, biome.getKey(), brush, sites);
            }
        }

        if (afterVanilla) {
            RiverTunnelLighting.decorate(frame.level);
        }
    }
}
