package com.whichonespink.rtg.decoration.helper;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.generation.RiverPassageQueries;

/**
 * Shares bounded tunnel-bed queries during one chunk's decoration pass, including absent columns.
 * Water-level biome ownership applies only between the detected bed and water surface.
 * Callers still check current water, support and placement rules before writing blocks.
 */
public final class UndergroundRiverColumns {

    public record Column(BlockPos bed, int waterY, String biome) {

        public boolean contains(BlockPos position) {

            return position.getY() > bed.getY() && position.getY() <= waterY;
        }
    }

    private final WorldGenLevel world;
    private final BlockPos origin;
    private final Column[] columns = new Column[48 * 48];
    private final boolean[] sampled = new boolean[48 * 48];
    private Climate.Sampler sampler;

    public UndergroundRiverColumns(WorldGenLevel world, BlockPos origin) {

        this.world = world;
        this.origin = origin;
    }

    UndergroundRiverColumns(WorldGenLevel world, BlockPos origin, Climate.Sampler sampler) {

        this(world, origin);
        this.sampler = sampler;
    }

    public static Column get(WorldGenLevel world, int x, int z) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.level != world) {
            return null;
        }

        if (frame.riverColumns == null) {
            frame.riverColumns = new UndergroundRiverColumns(world, frame.origin);
        }

        return frame.riverColumns.column(x, z);
    }

    public Column column(int x, int z) {

        // Keep all cached reads inside the centre chunk and its immediate neighbours.
        if (Math.abs(Math.floorDiv(x, 16) - Math.floorDiv(origin.getX(), 16)) > 1
            || Math.abs(Math.floorDiv(z, 16) - Math.floorDiv(origin.getZ(), 16)) > 1) {
            return null;
        }

        int localX = x - Math.floorDiv(origin.getX(), 16) * 16 + 16;
        int localZ = z - Math.floorDiv(origin.getZ(), 16) * 16 + 16;
        int slot = localZ * 48 + localX;
        if (sampled[slot]) {
            return columns[slot];
        }

        Column found = null;
        int sea = world.getSeaLevel();
        var probe = new BlockPos(x, sea - 1, z);
        if (DecorationWorldAccess.safe(world, probe)
            && world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) > sea
            && world.getBlockState(probe).getFluidState().is(FluidTags.WATER)) {
            if (sampler == null) {
                sampler = world.getLevel().getChunkSource().randomState().sampler();
            }

            if (RiverPassageQueries.freshwater(sampler, x, sea - 1, z, sea)) {
                found = find(world, x, z, sea);
            }
        }

        columns[slot] = found;
        sampled[slot] = true;
        return found;
    }

    public static Column find(WorldGenLevel world, int x, int z, int sea) {

        var surface = new BlockPos(x, sea - 1, z);
        if (!DecorationWorldAccess.safe(world, surface)
            || !world.getBlockState(surface).getFluidState().is(FluidTags.WATER)) {
            return null;
        }

        var key = world.getBiome(surface.above()).unwrapKey();
        String biome = key.isPresent() ? key.get().identifier().toString() : "";
        if (!biome.equals("minecraft:river") && !biome.equals("minecraft:frozen_river")) {
            return null;
        }

        for (int y = sea - 2; y >= sea - 8; y--) {
            var position = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, position)) {
                return null;
            }

            var state = world.getBlockState(position);
            if (state.getFluidState().is(FluidTags.WATER)) {
                continue;
            }

            if (state.isAir() || !state.getFluidState().isEmpty()) {
                return null;
            }

            return new Column(position, sea - 1, biome);
        }

        return null;
    }
}
