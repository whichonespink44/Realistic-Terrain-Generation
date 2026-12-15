package com.whichonespink.rtg.decoration.feature.iceberg;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Generates RTG iceberg shapes through Minecraft's feature interface and biome recipe brushes.
 * Regional seeds and world-coordinate shape functions let each chunk reconstruct the same iceberg,
 * while block reads and writes stay inside the current chunk.
 *
 * <p>Placement checks frozen-ocean biomes, water depth and clearance one column at a time. Shallow
 * water reduces the visible height. Body, accent and detail materials are chosen from slope and
 * noise shading, with a fixed five-block underside below sea level.
 *
 * <p>The brush adapter temporarily restricts placement to its target biome and restores the previous
 * thread-local target afterwards. It doesn't consume the caller's placement Random.
 */
public final class Icebergs extends Feature<IcebergSettings> {

    public static final Icebergs FEATURE = new Icebergs();
    public static final ThreadLocal<Boolean> REPLACE_SURFACE = new ThreadLocal<>();
    private static final ThreadLocal<String> TARGET = new ThreadLocal<>();

    private Icebergs() {

        super(IcebergSettings.CODEC);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.FEATURE, Identifier.parse("rtg:iceberg"), FEATURE);
    }

    public static boolean frozen(String id) {

        return id.equals("minecraft:frozen_ocean") || id.equals("minecraft:deep_frozen_ocean");
    }

    public static boolean place(WorldGenLevel world, BlockPos position, String biome, Brush brush, Random unused) {

        if (brush.target() != BrushTarget.BIOME || !frozen(biome)) {
            return false;
        }

        String previous = TARGET.get();
        TARGET.set(biome);
        try {
            return FEATURE.place(brush.settings(IcebergSettings.class), world,
                world.getLevel().getChunkSource().getGenerator(), RandomSource.create(world.getSeed()), position);
        }
        finally {
            if (previous == null) {
                TARGET.remove();
            }
            else {
                TARGET.set(previous);
            }
        }
    }

    private static boolean replaceable(BlockState blockState) {

        return blockState.isAir() || blockState.is(Blocks.WATER) || blockState.is(Blocks.ICE) || blockState.is(
            Blocks.SNOW);
    }

    private static boolean material(BlockState blockState) {

        return (blockState.isSolidRender() || blockState.is(
            Blocks.ICE)) && blockState.getFluidState().isEmpty() && !(blockState.getBlock() instanceof FallingBlock);
    }

    /**
     * Shape and shading use global coordinates, never chunk-local noise or neighbour blocks.
     */
    private record Shape(int x, int z, int radius, int height, int depth, double cos, double sin, boolean split,
                         long seed, double roughness) {

        double top(int wx, int wz) {

            double u = ((wx - x) * cos + (wz - z) * sin) / radius, v = (-(wx - x) * sin + (wz - z) * cos) / (radius * .78);
            double edge = OpenSimplex2S.noise2(seed, wx / (radius * .4), wz / (radius * .4)) * roughness * .12;
            double d = u * u + v * v;
            if (d >= 1 + edge) {
                return -1;
            }

            // Faceted peaks and branching ridges, rather than a rounded iceberg dome.
            double warp = OpenSimplex2S.noise2(seed + 3, wx / (radius * .65), wz / (radius * .65)) * roughness * .10;
            u += warp;
            v -= warp * .6;
            double main = 1 - Math.max(Math.abs(u + .13) * 1.12, Math.abs(v) * 1.38) - Math.abs(u + v * .55) * .22;
            double shoulder = .65 - Math.max(Math.abs(u - .35) * 1.6, Math.abs(v + .16) * 1.7);
            double crest = split ? Math.max(main, shoulder) : main;
            double edgeFade = Math.min(1, Math.max(0, 1 - d / (1 + edge)) * 5);
            return height * Math.pow(Math.max(0, crest), 1.18) * edgeFade;
        }

        double underside(int wx, int wz) {

            return 5;
        }

    }

    public boolean place(FeaturePlaceContext<IcebergSettings> c) {

        var world = c.level();
        var settings = c.config();
        int sea = world.getSeaLevel(), ox = Math.floorDiv(c.origin().getX(), 16) * 16, oz = Math.floorDiv(
            c.origin().getZ(), 16) * 16;
        var chunk = world.getChunk(Math.floorDiv(ox, 16), Math.floorDiv(oz, 16), ChunkStatus.BIOMES, false);
        if (chunk == null) {
            return false;
        }

        var body = BuiltInRegistries.BLOCK.getValue(Identifier.parse(settings.body())).defaultBlockState();
        var accent = BuiltInRegistries.BLOCK.getValue(Identifier.parse(settings.accent())).defaultBlockState();
        var detail = BuiltInRegistries.BLOCK.getValue(Identifier.parse(settings.detail())).defaultBlockState();
        if (!material(body) || !material(accent) || !material(detail)) {
            return false;
        }

        int reach = (settings.maxWidth() + 1) / 2 + 4, cell = settings.maxWidth() + settings.spacing() + 64;
        boolean changed = false;
        var frame = ChunkDecorationContext.CURRENT.get();
        var brush = frame == null ? null : frame.brush;
        var regional = frame == null ? null : frame.regionalPlacement;

        // Centres vary by up to 32 blocks, leaving at least maxWidth + spacing between adjacent cells.
        // Both frozen-ocean variants use the same grid.
        for (int gx = Math.floorDiv(ox - reach, cell) - 1; gx <= Math.floorDiv(ox + 15 + reach, cell) + 1; gx++) {
            for (int gz = Math.floorDiv(oz - reach, cell) - 1; gz <= Math.floorDiv(oz + 15 + reach, cell) + 1; gz++) {
                long seed = GenerationSeed.derive(world.getSeed(), "rtg:iceberg-regions-v2", gx, gz);
                if (regional != null) {
                    seed = regional.seed("iceberg-site", gx, gz);
                }

                var random = new Random(seed);
                int cx = gx * cell + cell / 2 + random.nextInt(65) - 32, cz = gz * cell + cell / 2 + random.nextInt(
                    65) - 32;
                if (cx + reach < ox || cx - reach > ox + 15 || cz + reach < oz || cz - reach > oz + 15) {
                    continue;
                }

                if (regional != null && !regional.accepts(cx, cz, 0)) {
                    continue;
                }

                if (random.nextDouble() >= settings.siteChance()) {
                    continue;
                }

                if (brush != null) {
                    double patch = (OpenSimplex2S.noise2(world.getSeed() ^ 0x49ceL, cx / brush.patchScale(),
                        cz / brush.patchScale()) + 1) * .5;
                    if (random.nextDouble() > 1 - brush.patchStrength() + brush.patchStrength() * Math.clamp(
                        (patch - .3) / .4, 0, 1)) {
                        continue;
                    }
                }

                int height = settings.minHeight() + random.nextInt(
                    settings.maxHeight() - settings.minHeight() + 1), width = settings.minWidth() + random.nextInt(
                    settings.maxWidth() - settings.minWidth() + 1), depth = settings.minDepth() + random.nextInt(
                    settings.maxDepth() - settings.minDepth() + 1);
                double angle = random.nextDouble() * Math.PI * 2;
                var shape = new Shape(cx, cz, (width + 1) / 2, height, depth, Math.cos(angle), Math.sin(angle),
                    random.nextDouble() < settings.splitChance(), random.nextLong(), settings.roughness());
                for (int x = ox; x < ox + 16; x++) {
                    for (int z = oz; z < oz + 16; z++) {
                        double top = shape.top(x, z);
                        if (top < .5) {
                            continue;
                        }

                        String biome = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(sea - 1),
                            QuartPos.fromBlock(z)).unwrapKey().map(k -> k.identifier().toString()).orElse("");
                        if (!frozen(biome) || TARGET.get() != null && !TARGET.get().equals(biome)) {
                            continue;
                        }

                        var anchor = new BlockPos(x, sea - 1, z);
                        var water = chunk.getBlockState(anchor);
                        if (!water.is(Blocks.WATER) && !water.is(Blocks.ICE)) {
                            continue;
                        }

                        if (brush != null && !brush.distribution().filters().allows(world, anchor.above())) {
                            continue;
                        }

                        // Bounded local-column probe: never request adjacent chunks to check the seabed.
                        int waterDepth = 0;
                        for (int y = sea - 1; y >= Math.max(world.getMinY(), sea - settings.minOceanDepth() - 6); y--) {
                            var state = chunk.getBlockState(new BlockPos(x, y, z));
                            if (!state.is(Blocks.WATER) && !state.is(Blocks.ICE)) {
                                break;
                            }

                            waterDepth++;
                        }

                        if (waterDepth < settings.minOceanDepth()) {
                            continue;
                        }

                        double depthBlend = Math.clamp((waterDepth - settings.minOceanDepth()) / 6.0, 0, 1);
                        top *= depthBlend * depthBlend * (3 - 2 * depthBlend);
                        if (top < .5) {
                            continue;
                        }

                        int floor = -5, upper = Math.min((int) Math.floor(top), world.getMaxY() - sea - 1);
                        boolean clear = true;
                        for (int y = 0; y <= upper; y++) {
                            if (!replaceable(chunk.getBlockState(new BlockPos(x, sea + y, z)))) {
                                clear = false;
                                break;
                            }
                        }

                        if (!clear) {
                            continue;
                        }

                        double dx = (shape.top(x + 2, z) - shape.top(x - 2, z)) / 4, dz = (shape.top(x,
                            z + 2) - shape.top(x, z - 2)) / 4;
                        double slope = Math.hypot(dx, dz), facing = (dx * .65 + dz * .76) / Math.sqrt(
                            1 + slope * slope);
                        double hollow = Math.max(0,
                            (shape.top(x + 4, z) + shape.top(x - 4, z) + shape.top(x, z + 4) + shape.top(x,
                                z - 4)) / 4 - top);
                        double broad = OpenSimplex2S.noise2(shape.seed + 1, x / 24.0, z / 24.0);
                        double shade = .5 + facing * .38 + Math.min(.18, hollow * .06) + Math.min(.12,
                            slope * .025) + broad * .12;
                        for (int y = floor; y <= upper; y++) {
                            double seam = settings.detailCoverage() > 0 && y >= upper - 2 ? OpenSimplex2S.noise2(
                                shape.seed + 2, (x + y * .35) / 11.0, (z - y * .2) / 11.0) : -1;
                            boolean dark = shade + (y < 0 ? .08 : 0) > .95 - settings.shading() * .65;
                            var block = dark ? accent : body;
                            if (settings.detailCoverage() > 0 && seam > 1 - settings.detailCoverage() * 10 && Math.abs(
                                y - upper) < 3) {
                                block = detail;
                            }

                            world.setBlock(new BlockPos(x, sea + y, z), block, 2);
                            changed = true;
                        }
                    }
                }
            }
        }

        return changed;
    }
}
