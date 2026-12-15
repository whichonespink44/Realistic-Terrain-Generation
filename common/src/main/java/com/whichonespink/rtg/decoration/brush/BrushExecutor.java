package com.whichonespink.rtg.decoration.brush;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.custom.CustomDecorationExecutor;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;
import com.whichonespink.rtg.decoration.feature.iceberg.Icebergs;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverage;
import com.whichonespink.rtg.decoration.feature.tree.species.dracaena.DracaenaCinnabariPlacement;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverColumns;
import com.whichonespink.rtg.decoration.region.RegionalPlacement;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter.BankSite;

/**
 * Runs one recipe brush with its placement candidates and random stream.
 *
 * <p>Ordinary brushes derive their seed from the world, biome, brush id and chunk origin. Attempts select
 * either biome surface columns or prepared bank sites, then apply patch noise and placement checks before
 * calling the built-in placer or custom callback. Underwater brushes can instead target a cached tunnel bed.
 *
 * <p>Dracaena and iceberg brushes use their dedicated placement paths. The active brush in the chunk
 * context lets placement helpers apply its filters and bank restrictions. That state is cleared in a
 * finally block after ordinary and iceberg execution.
 */
public final class BrushExecutor {

    public static int anchorReach(Brush brush) {

        if (DracaenaCinnabariPlacement.handles(brush)) {
            return DracaenaCinnabariPlacement.anchorReach();
        }

        if (brush.type().equals("rtg:icebergs")) {
            return (brush.settings(IcebergSettings.class).maxWidth() + 1) / 2 + 4;
        }

        return 0;
    }

    public static void execute(ChunkDecorationContext frame, String biome, Brush brush, List<BankSite> sites) {

        execute(frame, biome, brush, sites, null);
    }

    public static void execute(ChunkDecorationContext frame, String biome, Brush brush, List<BankSite> sites,
                               RegionalPlacement regional) {

        var previous = frame.regionalPlacement;
        frame.regionalPlacement = regional;
        try {
            executeBrush(frame, biome, brush, sites);
        }
        finally {
            frame.regionalPlacement = previous;
        }
    }

    private static void executeBrush(ChunkDecorationContext frame, String biome, Brush brush, List<BankSite> sites) {

        var regional = frame.regionalPlacement;
        var placer = BrushRegistry.get(brush.type());
        if (!brush.enabled() || (placer == null && brush.custom() == null)) {
            return;
        }

        if (SnowCoverage.handles(brush)) {
            frame.snowCoverage.add(new SnowCoverage.Request(biome, brush, regional));
            return;
        }

        if (DracaenaCinnabariPlacement.handles(brush)) {
            DracaenaCinnabariPlacement.place(frame.level, frame.origin, biome, brush);
            return;
        }

        if (brush.type().equals("rtg:icebergs")) {
            frame.brush = brush;
            try {
                Icebergs.place(frame.level, frame.origin, biome, brush, new Random(0));
            }
            finally {
                frame.brush = null;
            }

            return;
        }

        long seed = GenerationSeed.derive(frame.level.getSeed(), biome + "/" + brush.id(), frame.origin.getX(),
            frame.origin.getZ());
        if (regional != null) {
            seed = regional.seed("opportunities", frame.origin.getX(), frame.origin.getZ());
        }

        var random = new Random(seed);
        int attempts = (int) brush.attempts() + (random.nextDouble() < brush.attempts() % 1 ? 1 : 0);
        List<BankSite> candidates;
        if (brush.target() == BrushTarget.BIOME) {
            candidates = List.of();
        }
        else {
            candidates = sites.stream().filter(site -> site.biome().equals(biome)
                && BrushPlacementRules.substrate(frame.level, site.pos(), brush.target())).toList();
        }

        if (brush.target() != BrushTarget.BIOME && candidates.isEmpty()) {
            return;
        }

        frame.brush = brush;
        try {
            for (int i = 0; i < attempts; i++) {
                BlockPos pos;
                if (brush.target() == BrushTarget.BIOME) {
                    int x = frame.origin.getX() + random.nextInt(16), z = frame.origin.getZ() + random.nextInt(
                        16);
                    UndergroundRiverColumns.Column underground = null;
                    if (UnderwaterPlacement.handles(brush)) {
                        underground = UndergroundRiverColumns.get(frame.level, x, z);
                    }

                    if (underground != null && underground.biome().equals(biome)) {
                        pos = underground.bed().above();
                    }
                    else {
                        pos = new BlockPos(x, frame.level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
                    }
                }
                else {
                    pos = candidates.get(random.nextInt(candidates.size())).pos();
                }

                int x = pos.getX(), z = pos.getZ();
                long patchSeed = GenerationSeed.derive(frame.level.getSeed(), brush.id(), 0, 0);
                if (regional != null) {
                    patchSeed = regional.seed("patch", 0, 0);
                }

                double noise = (OpenSimplex2S.noise2(patchSeed,
                    x / brush.patchScale(),
                    z / brush.patchScale()) + 1) * .5;
                if (random.nextDouble() > 1 - brush.patchStrength() + brush.patchStrength() * Math.clamp(
                    (noise - .3) / .4,
                    0, 1)) {
                    continue;
                }

                if (regional != null && !regional.accepts(x, z, i)) {
                    continue;
                }

                boolean allowed;
                if (brush.target() == BrushTarget.BIOME) {
                    if (UnderwaterPlacement.handles(brush)) {
                        allowed = UnderwaterPlacement.matchesBiome(frame.level, pos, biome);
                    }
                    else {
                        allowed = BrushPlacementRules.sameBiome(frame.level, pos, biome);
                    }
                }
                else {
                    allowed = BrushPlacementRules.placement(frame.level, pos, biome);
                }

                if (allowed) {
                    Random placementRandom = random;
                    if (regional != null) {
                        placementRandom = new Random(
                            regional.seed("object/" + i, frame.origin.getX(), frame.origin.getZ()));
                    }

                    if (brush.custom() == null) {
                        placer.place(frame.level, pos, biome, brush, placementRandom);
                    }
                    else if (brush.distribution().filters().allows(frame.level, pos)) {
                        CustomDecorationExecutor.place(frame.level, pos, biome, brush, placementRandom);
                    }
                }
            }
        }
        finally {
            frame.brush = null;
        }
    }
}
