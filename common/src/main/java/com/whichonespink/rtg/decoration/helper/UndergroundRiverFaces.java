package com.whichonespink.rtg.decoration.helper;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;

/**
 * Finds dry tunnel walls and ceilings inside the exact passage envelope.
 *
 * <p>Faces belong to the chunk containing their solid support. The one-block border supplies adjacent
 * air without duplicating supports across chunks. Connected caves aren't traversed, and open columns
 * without a roof inside the passage height range are excluded.
 *
 * <p>The decoration context retains only an immutable candidate list. Consumers must recheck support,
 * air and placement rules after earlier painting or decoration has changed blocks.
 */
public final class UndergroundRiverFaces {

    public record Face(BlockPos support, Direction outward) {

        public BlockPos air() {

            return support.relative(outward);
        }

        public boolean ceiling() {

            return outward == Direction.DOWN;
        }
    }

    record Detection(List<Face> faces, List<BlockPos> footing) {

    }

    public static List<BlockPos> footing(WorldGenLevel world) {

        get(world);
        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.level != world || frame.riverFooting == null) {
            return List.of();
        }

        return frame.riverFooting;
    }

    private static final Direction[] DIRECTIONS = {
        Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private UndergroundRiverFaces() {

    }

    public static List<Face> get(WorldGenLevel world) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.level != world) {
            return List.of();
        }

        if (frame.riverFaces == null) {
            var sampler = world.getLevel().getChunkSource().randomState().sampler();
            var routing = RiverRouting.find(sampler.weirdness());
            if (routing != null) {
                var detected = detect(world, frame.origin, routing.passage());
                frame.riverFaces = detected.faces();
                frame.riverFooting = detected.footing();
            }
            else {
                frame.riverFaces = List.of();
            }
        }

        return frame.riverFaces;
    }

    static List<Face> find(WorldGenLevel world, BlockPos origin, DensityFunction passage) {

        return detect(world, origin, passage).faces();
    }

    static Detection detect(WorldGenLevel world, BlockPos origin, DensityFunction passage) {

        if (passage.minValue() >= 0) {
            return new Detection(List.of(), List.of());
        }

        int baseX = Math.floorDiv(origin.getX(), 16) * 16;
        int baseZ = Math.floorDiv(origin.getZ(), 16) * 16;
        int bottom = world.getSeaLevel() - 1;
        int height = RiverPassageDensity.MAXIMUM_CLEARANCE + 2;
        BlockState[] blocks = new BlockState[18 * 18 * height];
        byte[] membership = new byte[blocks.length];
        boolean[] covered = new boolean[blocks.length];
        var probe = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 18; z++) {
            for (int x = 0; x < 18; x++) {
                boolean roof = false;
                for (int y = height - 1; y >= 0; y--) {
                    probe.set(baseX + x - 1, bottom + y, baseZ + z - 1);
                    int slot = index(x, y, z, height);
                    if (!DecorationWorldAccess.safe(world, probe)) {
                        continue;
                    }

                    BlockState state = world.getBlockState(probe);
                    blocks[slot] = state;
                    covered[slot] = roof;
                    if (!roof && state.isFaceSturdy(world, probe, Direction.DOWN)
                        && !inside(passage, membership, slot, probe)) {
                        roof = true;
                    }
                }
            }
        }

        List<Face> faces = new ArrayList<>();
        for (int z = 1; z <= 16; z++) {
            for (int x = 1; x <= 16; x++) {
                for (int y = 1; y < height; y++) {
                    int slot = index(x, y, z, height);
                    BlockState state = blocks[slot];
                    if (state == null || state.isAir() || !state.getFluidState().isEmpty()) {
                        continue;
                    }

                    probe.set(baseX + x - 1, bottom + y, baseZ + z - 1);
                    for (Direction direction : DIRECTIONS) {
                        int adjacentY = y + direction.getStepY();
                        if (adjacentY < 1) {
                            continue;
                        }

                        int adjacent = index(x + direction.getStepX(), adjacentY,
                            z + direction.getStepZ(), height);
                        BlockState air = blocks[adjacent];
                        if (air != null && air.isAir() && covered[adjacent]
                            && state.isFaceSturdy(world, probe, direction)
                            && inside(passage, membership, adjacent, probe.relative(direction))
                            && !inside(passage, membership, slot, probe)) {
                            faces.add(new Face(probe.immutable(), direction));
                        }
                    }
                }
            }
        }

        List<BlockPos> footing = new ArrayList<>();
        for (int z = 1; z <= 16; z++) {
            for (int x = 1; x <= 16; x++) {
                for (int y = 0; y < height - 2; y++) {
                    int slot = index(x, y, z, height);
                    int above = index(x, y + 1, z, height);
                    BlockState support = blocks[slot];
                    BlockState feet = blocks[above];
                    BlockState head = blocks[index(x, y + 2, z, height)];
                    if (support == null || feet == null || head == null || !feet.isAir() || !head.isAir()
                        || !covered[above]) {
                        continue;
                    }

                    probe.set(baseX + x - 1, bottom + y, baseZ + z - 1);
                    if (support.isFaceSturdy(world, probe, Direction.UP)
                        && inside(passage, membership, above, probe.above())) {
                        footing.add(probe.above().immutable());
                    }
                }
            }
        }

        return new Detection(List.copyOf(faces), List.copyOf(footing));
    }

    private static boolean inside(DensityFunction passage, byte[] membership, int slot, BlockPos position) {

        if (membership[slot] == 0) {
            double density = passage.compute(new DensityFunction.SinglePointContext(
                position.getX(), position.getY(), position.getZ()));
            membership[slot] = (byte) (density < 0 ? 1 : 2);
        }

        return membership[slot] == 1;
    }

    private static int index(int x, int y, int z, int height) {

        return (z * 18 + x) * height + y;
    }
}
