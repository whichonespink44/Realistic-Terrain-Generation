package com.whichonespink.rtg.surface.water;

import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.surface.biome.SurfaceBiomeWindow;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;
import com.whichonespink.rtg.surface.biome.SurfaceGeography;

import java.util.function.BiFunction;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Repairs near-water coastal materials before vegetation, using actual wet and dry surface columns.
 * Natural geography distinguishes ocean and shore terrain, and forced-biome previews skip this pass.
 *
 * <p>A three-by-three chunk area supplies a read-only snapshot, with safety checks for available positions.
 * Only the central chunk is painted. Sandy coasts receive supported sand and sandstone, while rocky coasts
 * replace soil gaps without overwriting existing rock texture. Shore-blend transitions and authored shore
 * palettes are left to their own painters.
 */
public final class CoastalSurfacePainter {

    public record Geography(boolean coastal, boolean ocean, boolean rocky) {

    }

    private record Column(int y, boolean wet, Geography geography) {

    }

    public static void paint(WorldGenLevel world, BlockPos origin) {

        var source = world.getLevel().getChunkSource().getGenerator().getBiomeSource();
        if (!(source instanceof SurfaceGeography geography) || geography.forcedSurfaceBiome()) {
            return;
        }

        var sampler = world.getLevel().getChunkSource().randomState().sampler();
        var biomes = new SurfaceBiomeWindow(origin.getX() - 16, origin.getZ() - 16, 48,
            geography.naturalSurfaceBiomeCellSize(), (x, z) -> geography.naturalSurfaceBiome(x, z, sampler));
        var generator = world.getLevel().getChunkSource().getGenerator();
        var blend = SurfaceBleed.create(world, generator, origin.getX(), origin.getZ());
        var book = SurfaceRuntime.book(world, generator);
        paint(world, origin, world.getSeaLevel(), (x, z) -> {
            String biome = biomes.get(x, z);
            boolean ocean = biome.contains("ocean");
            boolean shore = biome.endsWith(":beach") || biome.endsWith(":snowy_beach") || biome.endsWith(
                ":stony_shore");
            return new Geography(ocean || shore, ocean,
                (ocean || shore) && (biome.endsWith(":stony_shore") || geography.rockyCoast(x, z, sampler)));
        }, blend, book);
    }

    private static boolean hasEnabledMix(SurfaceBook book, String biome) {

        for (var rule : book.activeRules(biome)) {
            if (rule.enabled()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Injectable geographic classification for block-level regression fixtures.
     */
    public static void paint(WorldGenLevel world, BlockPos origin, int sea,
                             BiFunction<Integer, Integer, Geography> geography) {

        paint(world, origin, sea, geography, null, null);
    }

    private static void paint(WorldGenLevel world, BlockPos origin, int sea,
                              BiFunction<Integer, Integer, Geography> geography, SurfaceBleed blend, SurfaceBook book) {

        int minX = origin.getX() - 16, minZ = origin.getZ() - 16;
        var columns = new Column[48][48];
        for (int x = 0; x < 48; x++) {
            for (int z = 0; z < 48; z++) {
                int bx = minX + x, bz = minZ + z;
                if (!DecorationWorldAccess.safe(world, new BlockPos(bx, sea, bz))) {
                    continue;
                }

                int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, bx, bz) - 1;
                if (y < sea - 4 || y > sea + 3) {
                    continue;
                }

                var position = new BlockPos(bx, y, bz);
                if (!DecorationWorldAccess.safe(world, position.above())) {
                    continue;
                }

                var top = world.getBlockState(position);
                var above = world.getBlockState(position.above());
                if (!substrate(top)) {
                    continue;
                }

                boolean wet = above.getFluidState().is(FluidTags.WATER);
                if (!wet && !above.isAir() && !above.is(Blocks.SNOW)) {
                    continue;
                }

                var g = geography.apply(bx, bz);
                if (!g.coastal()) {
                    continue;
                }

                columns[x][z] = new Column(y, wet, g);
            }
        }

        for (int x = 16; x < 32; x++) {
            for (int z = 16; z < 32; z++) {
                var c = columns[x][z];
                if (c == null) {
                    continue;
                }

                boolean nearWater = false, nearLand = false;
                int reach = c.wet() ? 4 : 16;
                for (int dx = -reach; dx <= reach; dx++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        if (dx * dx + dz * dz > reach * reach) {
                            continue;
                        }

                        var n = columns[x + dx][z + dz];
                        if (n == null) {
                            continue;
                        }

                        if (n.wet() && n.geography().ocean() && n.y() < sea) {
                            nearWater = true;
                        }

                        if (!n.wet() && n.y() >= sea - 1) {
                            nearLand = true;
                        }
                    }
                }

                if (c.wet() ? !nearLand : !nearWater) {
                    continue;
                }

                var p = new BlockPos(minX + x, c.y(), minZ + z);
                if (blend != null) {
                    String visible = world.getBiome(p).unwrapKey().orElseThrow().identifier().toString();
                    if (blend.inTransition(visible, p.getX(), p.getZ()) || (SurfaceBleed.participates(visible)
                        && (book.hasActiveBase(visible) || hasEnabledMix(book, visible)))) {
                        continue;
                    }
                }

                // Material replacement only. Stop at ores, structures or cavities. Sand has solid sandstone support.
                for (int d = 2; d >= 0; d--) {
                    boolean solid = true;
                    for (int k = 0; k <= d; k++) {
                        if (!substrate(world.getBlockState(p.below(k)))) {
                            solid = false;
                        }
                    }

                    if (!solid) {
                        continue;
                    }

                    var state = c.geography().rocky() ? Blocks.STONE.defaultBlockState() : (d == 0 ? Blocks.SAND : Blocks.SANDSTONE).defaultBlockState();
                    if (!c.geography().rocky() && d == 0 && !world.getBlockState(p.below()).isSolidRender()) {
                        continue;
                    }

                    // Keep existing rocky texture. Only repair soil gaps on rocky coasts.
                    if (c.geography().rocky() && !soil(world.getBlockState(p.below(d)))) {
                        continue;
                    }

                    world.setBlock(p.below(d), state, 2);
                }
            }
        }
    }

    private static boolean soil(BlockState blockState) {

        return blockState.is(Blocks.GRASS_BLOCK) || blockState.is(Blocks.DIRT) || blockState.is(Blocks.COARSE_DIRT) || blockState.is(Blocks.PODZOL);
    }

    private static boolean substrate(BlockState blockState) {

        return soil(blockState) || blockState.is(Blocks.SAND) || blockState.is(Blocks.SANDSTONE) || blockState.is(Blocks.STONE) || blockState.is(Blocks.GRAVEL);
    }
}
