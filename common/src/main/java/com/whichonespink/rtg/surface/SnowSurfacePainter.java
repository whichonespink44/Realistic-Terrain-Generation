package com.whichonespink.rtg.surface;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Finishes opted-in snow surfaces after decoration by expressing fractional terrain height as snow layers.
 * It restores exposed soil to snow blocks and leaves exposed rock or authored mix materials uncovered.
 *
 * <p>Candidate columns are checked against structure bounds before any painting. Only surviving snow-ground
 * sites need density samples. A native interpolation graph supplies the solid-to-air crossing, including
 * structure influence and blending, without evaluating aquifer fluids. Cuts that don't match that crossing
 * receive no fractional cap.
 */
public final class SnowSurfacePainter {

    public record Site(BlockPos ground, Set<net.minecraft.world.level.block.Block> mixes) {

        public Site(BlockPos ground) {

            this(ground, Set.of());
        }
    }

    private record Query(int site, BlockPos pos, boolean above) {

    }

    public static void paint(WorldGenLevel world, ChunkAccess chunk, StructureManager structures, ChunkGenerator generator) {

        if (!GenerationIdentity.rtg(generator) || !(generator instanceof NoiseBasedChunkGenerator noiseGenerator)) {
            return;
        }

        var book = SurfaceRuntime.book(world, generator);
        var biomeMixes = new HashMap<String, Set<net.minecraft.world.level.block.Block>>();
        var sites = new ArrayList<Site>();
        int ox = chunk.getPos().getMinBlockX(), oz = chunk.getPos().getMinBlockZ();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int bx = ox + x, bz = oz + z;
                int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz) - 1;
                var position = new BlockPos(bx, y, bz);
                if (world.getBlockState(position).is(Blocks.SNOW)) {
                    position = position.below();
                }

                if (position.getY() + 1 >= world.getMaxY()) {
                    continue;
                }

                var key = world.getBiome(position.above()).unwrapKey();
                if (key.isEmpty() || !book.steppedSnow(key.get().identifier().toString())) {
                    continue;
                }

                var mixBlocks = biomeMixes.computeIfAbsent(key.get().identifier().toString(), biome -> {
                    var blocks = new HashSet<net.minecraft.world.level.block.Block>();
                    for (var rule : book.rules(biome)) {
                        var id = net.minecraft.resources.Identifier.parse(rule.block());
                        if (rule.enabled() && net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id)) {
                            blocks.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(id));
                        }
                    }

                    return blocks;
                });
                if (!eligible(world, position, mixBlocks)) {
                    continue;
                }

                sites.add(new Site(position, mixBlocks));
            }
        }

        if (sites.isEmpty()) {
            return; // No structure lookup or density graph in other biomes.
        }

        // Protect authored structure snow/soil as well as roofs and entrances.
        var pieces = structures.startsForStructure(chunk.getPos(), structure -> true).stream()
            .flatMap(start -> start.getPieces().stream()).map(piece -> piece.getBoundingBox()).toList();
        sites.removeIf(site -> protectedByStructure(site.ground(), pieces));
        if (sites.isEmpty()) {
            return;
        }

        // Restore a white substrate on exposed soil, including banks outside the paint reach.
        // Do this before density validation: cut banks can lack a valid fractional cap.
        sites.removeIf(site -> {
            if (restoreSnowGround(world, site.ground())) {
                return false;
            }

            clearPatch(world, site.ground(), site.mixes());
            return true;
        });
        if (sites.isEmpty()) {
            return;
        }

        var random = world.getLevel().getChunkSource().randomState();
        var settings = noiseGenerator.generatorSettings().value();
        var blender = world instanceof WorldGenRegion region ? Blender.of(region) : Blender.empty();
        var densities = sample(sites, chunk.getPos(), random, settings,
            Beardifier.forStructuresInChunk(structures, chunk.getPos()), blender);
        for (int i = 0; i < sites.size(); i++) {
            var ground = sites.get(i).ground();
            double height = TerrainQueryCache.height(random.sampler(), ground.getX(), ground.getZ());
            int layers = layers(densities[i][0], densities[i][1], height - ground.getY());
            if (layers >= 0) {
                paintColumn(world, ground, layers);
            }
        }
    }

    public static boolean protectedByStructure(BlockPos ground,
                                               List<net.minecraft.world.level.levelgen.structure.BoundingBox> pieces) {

        return pieces.stream().anyMatch(box -> box.isInside(ground) || box.isInside(ground.above()));
    }

    /**
     * Reject modified/cut surfaces whose solid-to-air boundary doesn't match the density.
     */
    public static int layers(double solid, double above) {

        if (!Double.isFinite(solid) || !Double.isFinite(above) || solid <= 0 || above > 0) {
            return -1;
        }

        double fraction = solid / (solid - above);
        return Math.clamp((int) Math.floor(fraction * 8), 0, 7);
    }

    static int layers(double solid, double above, double fraction) {

        int crossing = layers(solid, above);
        if (crossing < 0 || !(fraction > 0 && fraction <= 1)) {
            return crossing;
        }

        // Air-side density is compressed. Use the terrain height only within the verified block interval.
        return Math.min(7, (int) Math.floor(fraction * 8));
    }

    private static boolean substrate(BlockState blockState) {

        return DecorationGround.soil(blockState)
            || blockState.is(Blocks.SNOW_BLOCK) || blockState.is(Blocks.POWDER_SNOW) || blockState.is(Blocks.ICE) || blockState.is(Blocks.PACKED_ICE) || blockState.is(Blocks.BLUE_ICE)
            || blockState.is(Blocks.MOSS_BLOCK) || blockState.is(Blocks.GRAVEL) || blockState.is(Blocks.TUFF) || blockState.is(Blocks.STONE)
            || blockState.is(Blocks.ANDESITE) || blockState.is(Blocks.CLAY) || blockState.is(Blocks.MUD);
    }

    private static boolean eligible(WorldGenLevel world, BlockPos position) {

        return eligible(world, position, Set.of());
    }

    private static boolean eligible(WorldGenLevel world, BlockPos position, Set<net.minecraft.world.level.block.Block> mixes) {

        var above = world.getBlockState(position.above());
        return (substrate(world.getBlockState(position)) || mixes.contains(world.getBlockState(position).getBlock())) && (above.isAir() || above.is(Blocks.SNOW));
    }

    /**
     * Restore exposed soil to snow without changing height, rock, ice, water or decorations.
     */
    public static boolean restoreSnowGround(WorldGenLevel world, BlockPos position) {

        var ground = world.getBlockState(position);
        var above = world.getBlockState(position.above());
        if (!above.isAir() && !above.is(Blocks.SNOW)) {
            return false;
        }

        if (ground.is(Blocks.SNOW_BLOCK)) {
            return true;
        }

        if (!(DecorationGround.soil(ground)
            || ground.is(Blocks.MOSS_BLOCK) || ground.is(Blocks.GRAVEL)
            || ground.is(Blocks.CLAY) || ground.is(Blocks.MUD))) {
            return false;
        }

        world.setBlock(position, Blocks.SNOW_BLOCK.defaultBlockState(), 2);
        return true;
    }

    /**
     * Preserve exposed mix material. Clear native snow without neighbour-update cascades.
     */
    public static boolean clearPatch(WorldGenLevel world, BlockPos position) {

        return clearPatch(world, position, Set.of());
    }

    private static boolean clearPatch(WorldGenLevel world, BlockPos position, Set<net.minecraft.world.level.block.Block> mixes) {

        if (!eligible(world, position, mixes) || world.getBlockState(position).is(Blocks.SNOW_BLOCK)) {
            return false;
        }

        if (world.getBlockState(position.above()).is(Blocks.SNOW)) {
            world.setBlock(position.above(), Blocks.AIR.defaultBlockState(), 2);
        }

        var ground = world.getBlockState(position);
        if (ground.hasProperty(BlockStateProperties.SNOWY) && ground.getValue(BlockStateProperties.SNOWY)) {
            world.setBlock(position, ground.setValue(BlockStateProperties.SNOWY, false), 2);
        }

        return true;
    }

    /**
     * Only full snow ground receives a cap. Surface mixes are never converted to snow.
     */
    public static boolean paintColumn(WorldGenLevel world, BlockPos position, int layers) {

        if (layers < 0 || layers > 7 || !world.getBlockState(position).is(Blocks.SNOW_BLOCK) || !eligible(world, position)) {
            return false;
        }

        BlockState cap;
        if (layers == 0) {
            cap = Blocks.AIR.defaultBlockState();
        }
        else {
            cap = Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, layers);
        }

        world.setBlock(position.above(), cap, 2);
        return true;
    }

    /**
     * One native interpolation graph per affected chunk. Sample each occupied noise cell once.
     */
    public static double[][] sample(List<Site> sites, ChunkPos chunk, RandomState random,
                                    NoiseGeneratorSettings settings, DensityFunctions.BeardifierOrMarker beard, Blender blender) {

        var result = new double[sites.size()][2];
        for (var pair : result) {
            Arrays.fill(pair, Double.NaN);
        }

        if (sites.isEmpty()) {
            return result;
        }

        var full = settings.noiseSettings();

        // Keep native cell alignment, but do not prepare underground/sky slices we never read.
        int low = sites.stream().mapToInt(site -> site.ground().getY()).min().orElse(full.minY());
        int high = sites.stream().mapToInt(site -> site.ground().getY() + 1).max().orElse(low);
        int bottom = Math.max(full.minY(), Math.floorDiv(low, 16) * 16);
        int top = Math.min(full.minY() + full.height(), (Math.floorDiv(high, 16) + 1) * 16);
        if (top <= bottom) {
            return result;
        }

        var shape = NoiseSettings.create(bottom, top - bottom, full.noiseSizeHorizontal(), full.noiseSizeVertical());
        int width = shape.getCellWidth(), height = shape.getCellHeight();
        int cells = 16 / width, ox = chunk.getMinBlockX(), oz = chunk.getMinBlockZ();
        var buckets = new HashMap<Integer, TreeMap<Integer, List<Query>>>();
        for (int i = 0; i < sites.size(); i++) {
            for (int dy = 0; dy <= 1; dy++) {
                var position = sites.get(i).ground().above(dy);
                int cx = Math.floorDiv(position.getX() - ox, width), cz = Math.floorDiv(position.getZ() - oz, width);
                if (cx < 0 || cx >= cells || cz < 0 || cz >= cells || position.getY() < shape.minY()
                    || position.getY() >= shape.minY() + shape.height()) {
                    continue;
                }

                int cy = Math.floorDiv(position.getY() - shape.minY(), height);
                buckets.computeIfAbsent(cx * cells + cz, k -> new TreeMap<>())
                    .computeIfAbsent(cy, k -> new ArrayList<>()).add(new Query(i, position, dy == 1));
            }
        }

        // Aquifer is never evaluated: only interpolated solid density is requested.
        var fluid = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
        var noise = new Sampler(cells, random, ox, oz, shape, beard, settings, (x, y, z) -> fluid, blender);
        noise.initializeForFirstCellX();
        try {
            for (int cx = 0; cx < cells; cx++) {
                noise.advanceCellX(cx);
                for (int cz = 0; cz < cells; cz++) {
                    var ys = buckets.get(cx * cells + cz);
                    if (ys == null) {
                        continue;
                    }

                    for (var entry : ys.entrySet()) {
                        noise.selectCellYZ(entry.getKey(), cz);
                        for (var q : entry.getValue()) {
                            var p = q.pos();
                            noise.updateForY(p.getY(), Math.floorMod(p.getY() - shape.minY(), height) / (double) height);
                            noise.updateForX(p.getX(), Math.floorMod(p.getX(), width) / (double) width);
                            noise.updateForZ(p.getZ(), Math.floorMod(p.getZ(), width) / (double) width);
                            result[q.site()][q.above() ? 1 : 0] = noise.density();
                        }
                    }
                }

                noise.swapSlices();
            }
        }
        finally {
            noise.stopInterpolation();
        }

        return result;
    }

    private static final class Sampler extends NoiseChunk {

        Sampler(int cells, RandomState random, int x, int z, NoiseSettings shape,
                DensityFunctions.BeardifierOrMarker beard, NoiseGeneratorSettings settings,
                Aquifer.FluidPicker fluid, Blender blender) {

            super(cells, random, x, z, shape, beard, settings, fluid, blender);
        }

        double density() {

            return getInterpolatedDensity();
        }
    }

    private SnowSurfacePainter() {

    }
}
