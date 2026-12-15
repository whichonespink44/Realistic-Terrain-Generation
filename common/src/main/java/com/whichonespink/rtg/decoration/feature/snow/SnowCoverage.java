package com.whichonespink.rtg.decoration.feature.snow;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.region.RegionalPlacement;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.SnowSurfacePainter;

/**
 * Fills snow gaps and thickens thin snow once, after vegetation has finished placing.
 */
public final class SnowCoverage {

    public record Request(String biome, Brush brush, RegionalPlacement regional) {

    }

    private record Candidate(BlockPos pos, int layers) {

    }

    public static boolean handles(Brush brush) {

        return brush.type().equals(SnowLayers.ID) && brush.settings(PatchSettings.class).snowCoverage().enabled();
    }

    public static boolean covered(long seed, int x, int z, SnowCoverageSettings settings) {

        if (settings.amount() <= 0) {
            return false;
        }

        return settings.amount() >= 1 || OpenSimplex2S.noise2(seed, x / settings.scale(), z / settings.scale())
            > 1 - 2 * settings.amount();
    }

    public static BlockPos ground(WorldGenLevel world, int x, int z) {

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 128); y--) {
            var pos = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, pos)) {
                return null;
            }

            var state = world.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                return null;
            }

            if (DecorationGround.soil(state) || state.is(BlockTags.SUPPORTS_VEGETATION)
                || state.is(Blocks.SNOW_BLOCK)) {
                return pos.above();
            }

            if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(Blocks.SNOW)
                || state.is(Blocks.VINE) || state.canBeReplaced()) {
                continue;
            }

            // Solid roofs, timber and rocks terminate the search.
            return null;
        }

        return null;
    }

    public static boolean place(WorldGenLevel world, BlockPos pos) {

        return place(world, pos, 1);
    }

    public static boolean place(WorldGenLevel world, BlockPos pos, int layers) {

        var existing = world.getBlockState(pos);
        int target = Math.clamp(layers, 1, 8);
        if ((!existing.isAir() && !existing.is(Blocks.SNOW))
            || !world.getBiome(pos).value().shouldSnow(world, pos)) {
            return false;
        }

        if (existing.is(Blocks.SNOW) && existing.getValue(BlockStateProperties.LAYERS) >= target) {
            return false;
        }

        var snow = Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, target);
        if (!world.setBlock(pos, snow, 2)) {
            return false;
        }

        var below = pos.below();
        var state = world.getBlockState(below);
        if (state.hasProperty(BlockStateProperties.SNOWY)) {
            world.setBlock(below, state.setValue(BlockStateProperties.SNOWY, true), 2);
        }

        return true;
    }

    public static void finish(ChunkDecorationContext frame, ChunkAccess chunk, StructureManager structures) {

        if (frame.snowCoverage.isEmpty()) {
            return;
        }

        var candidates = new ArrayList<Candidate>();
        var previousBrush = frame.brush;
        try {
            for (var request : frame.snowCoverage) {
                frame.brush = request.brush();
                collect(frame, request, candidates);
            }
        }
        finally {
            frame.brush = previousBrush;
            frame.snowCoverage.clear();
        }

        if (candidates.isEmpty()) {
            return;
        }

        var bounds = new ArrayList<BoundingBox>();
        for (var start : structures.startsForStructure(chunk.getPos(), SnowCoverage::protectStructure)) {
            for (var piece : start.getPieces()) {
                bounds.add(piece.getBoundingBox());
            }
        }

        for (var candidate : candidates) {
            var pos = candidate.pos();
            if (!SnowSurfacePainter.protectedByStructure(pos.below(), bounds)) {
                place(frame.level, pos, candidate.layers());
            }
        }
    }

    private static boolean protectStructure(Structure structure) {

        return true;
    }

    private static void collect(ChunkDecorationContext frame, Request request, List<Candidate> candidates) {

        var brush = request.brush();
        var settings = brush.settings(PatchSettings.class);
        boolean materialEnabled = false;
        for (var material : settings.variants()) {
            if (material.block().equals("minecraft:snow") && material.weight() > 0) {
                materialEnabled = true;
                break;
            }
        }

        if (!materialEnabled || settings.snowCoverage().amount() <= 0) {
            return;
        }

        long seed = GenerationSeed.derive(frame.level.getSeed(), brush.id(), 0, 0);
        if (request.regional() != null) {
            seed = request.regional().seed("patch", 0, 0);
        }

        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int bx = frame.origin.getX() + x;
                int bz = frame.origin.getZ() + z;
                if (!covered(seed, bx, bz, settings.snowCoverage())
                    || (request.regional() != null && !request.regional().accepts(bx, bz, 0))) {
                    continue;
                }

                var pos = ground(frame.level, bx, bz);
                if (pos == null || !DecorationWorldAccess.safe(frame.level, pos)
                    || !BrushPlacementRules.placement(frame.level, pos, request.biome())
                    || !brush.distribution().filters().allows(frame.level, pos)
                    || (settings.waterEdge() && !PlacementSupport.nearWater(frame.level, pos))) {
                    continue;
                }

                if (frame.level.getBiome(pos).value().shouldSnow(frame.level, pos)) {
                    int minimum = Math.clamp(settings.minSize(), 1, 8);
                    int maximum = Math.clamp(settings.maxSize(), minimum, 8);
                    long thickness = GenerationSeed.derive(seed, "snow_layers", bx, bz);
                    int layers = minimum + (int) Math.floorMod(thickness, (long) maximum - minimum + 1);
                    candidates.add(new Candidate(pos, layers));
                }
            }
        }
    }

    private SnowCoverage() {

    }
}
