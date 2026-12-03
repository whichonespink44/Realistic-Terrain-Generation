package com.whichonespink.rtg.decoration.helper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;

/**
 * Adds sparse hanging berries, then targets unlit tunnel footing with supported glow lichen.
 *
 * <p>Coverage is a conservative distance and clear-path estimate, not a query of unfinished native
 * lighting. Placement is bounded per chunk and doesn't consume recipe randomness. Existing blocks,
 * water and three blocks of headroom beneath vines are preserved.
 */
public final class RiverTunnelLighting {

    private record Light(BlockPos position, int strength) {

    }

    private record FootingOrder(long seed) implements Comparator<BlockPos> {

        @Override
        public int compare(BlockPos first, BlockPos second) {

            int height = Integer.compare(first.getY(), second.getY());
            if (height != 0) {
                return height;
            }

            return Long.compareUnsigned(hash(seed, first), hash(seed, second));
        }
    }

    private static final int[][] PATHS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};

    private RiverTunnelLighting() {

    }

    public static void decorate(WorldGenLevel world) {

        var faces = UndergroundRiverFaces.get(world);
        var footing = UndergroundRiverFaces.footing(world);
        if (!faces.isEmpty() || !footing.isEmpty()) {
            decorate(world, faces, footing, UndergroundRiverSettings.applied(world));
        }
    }

    static void decorate(WorldGenLevel world, List<UndergroundRiverFaces.Face> faces, List<BlockPos> footing) {

        decorate(world, faces, footing, UndergroundRiverSettings.defaults());
    }

    static void decorate(WorldGenLevel world, List<UndergroundRiverFaces.Face> faces, List<BlockPos> footing,
                         UndergroundRiverSettings settings) {

        if (!settings.enabled() || faces.isEmpty() && footing.isEmpty()) {
            return;
        }

        long seed = GenerationSeed.derive(world.getSeed(), "river/tunnel-lighting", 0, 0);
        List<Light> lights = new ArrayList<>();
        Map<Long, UndergroundRiverFaces.Face> ceilings = new TreeMap<>();
        for (var face : faces) {
            remember(world, face.air(), lights);
            if (!face.ceiling()) {
                continue;
            }

            BlockPos support = face.support();
            int cellX = Math.floorDiv(support.getX(), 8);
            int cellZ = Math.floorDiv(support.getZ(), 8);
            if (!vineCell(hash(seed, new BlockPos(cellX, 0, cellZ)), settings.vineAbundance())) {
                continue;
            }

            long cell = (long) cellX << 32 | cellZ & 0xffffffffL;
            var previous = ceilings.get(cell);
            if (previous == null || Long.compareUnsigned(hash(seed, support), hash(seed, previous.support())) < 0) {
                ceilings.put(cell, face);
            }
        }

        for (var face : ceilings.values()) {
            vine(world, face, hash(seed, face.support()), lights, settings);
        }

        for (BlockPos feet : footing) {
            remember(world, feet, lights);
        }

        List<BlockPos> targets = new ArrayList<>(footing);
        targets.sort(new FootingOrder(seed));
        int placed = 0;
        for (BlockPos feet : targets) {
            if (placed >= settings.lichenBudget()) {
                break;
            }

            if (!walkable(world, feet) || lit(world, feet, lights)) {
                continue;
            }

            boolean attached = false;
            for (var face : faces) {
                if (face.ceiling() || distance(feet, face.air()) > 4 || near(world, face.air(), lights, 3)) {
                    continue;
                }

                if (clear(world, face.air(), feet) && lichen(world, face.air(), face.outward().getOpposite())) {
                    lights.add(new Light(face.air(), 7));
                    placed++;
                    attached = true;
                    break;
                }
            }

            if (!attached && !near(world, feet, lights, 3) && lichen(world, feet, Direction.DOWN)) {
                lights.add(new Light(feet, 7));
                placed++;
            }
        }
    }

    private static void vine(WorldGenLevel world, UndergroundRiverFaces.Face face, long hash, List<Light> lights, UndergroundRiverSettings settings) {

        BlockPos top = face.air();
        if (!DecorationWorldAccess.safe(world, top)
            || !world.getBlockState(face.support()).isFaceSturdy(world, face.support(), Direction.DOWN)) {
            return;
        }

        int wanted = settings.minimumVineLength() + (int) Math.floorMod(hash,
            settings.maximumVineLength() - settings.minimumVineLength() + 1);
        int length = 0;
        for (int i = 0; i < wanted; i++) {
            BlockPos position = top.below(i);
            if (position.getY() < world.getSeaLevel() + 4 || !air(world, position)
                || !air(world, position.below()) || !air(world, position.below(2))
                || !air(world, position.below(3))) {
                break;
            }

            length++;
        }

        if (length < 2) {
            return;
        }

        for (int i = 0; i < length; i++) {
            BlockPos position = top.below(i);
            boolean berries = i == length - 1 || i % 3 == 2;
            BlockState state;
            if (i == length - 1) {
                state = Blocks.CAVE_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 25);
            }
            else {
                state = Blocks.CAVE_VINES_PLANT.defaultBlockState();
            }

            state = state.setValue(CaveVines.BERRIES, berries);
            world.setBlock(position, state, 2);
            if (berries) {
                lights.add(new Light(position, 14));
            }
        }
    }

    private static boolean lichen(WorldGenLevel world, BlockPos position, Direction attachment) {

        BlockPos support = position.relative(attachment);
        if (!air(world, position) || !DecorationWorldAccess.safe(world, support)
            || !world.getBlockState(support).isFaceSturdy(world, support, attachment.getOpposite())) {
            return false;
        }

        BlockState state = Blocks.GLOW_LICHEN.defaultBlockState()
            .setValue(MultifaceBlock.getFaceProperty(attachment), true);
        if (!state.canSurvive(world, position)) {
            return false;
        }

        return world.setBlock(position, state, 2);
    }

    private static boolean walkable(WorldGenLevel world, BlockPos feet) {

        BlockPos floor = feet.below();
        return air(world, feet) && air(world, feet.above()) && DecorationWorldAccess.safe(world, floor)
            && world.getBlockState(floor).isFaceSturdy(world, floor, Direction.UP);
    }

    private static void remember(WorldGenLevel world, BlockPos position, List<Light> lights) {

        if (!DecorationWorldAccess.safe(world, position)) {
            return;
        }

        int strength = world.getBlockState(position).getLightEmission();
        if (strength > 0) {
            lights.add(new Light(position, strength));
        }
    }

    private static boolean lit(WorldGenLevel world, BlockPos feet, List<Light> lights) {

        for (Light light : lights) {
            if (distance(light.position(), feet) <= light.strength() - 2
                && clear(world, light.position(), feet)) {
                return true;
            }
        }

        return false;
    }

    private static boolean near(WorldGenLevel world, BlockPos position, List<Light> lights, int spacing) {

        for (Light light : lights) {
            if (distance(light.position(), position) < spacing && clear(world, light.position(), position)) {
                return true;
            }
        }

        return false;
    }

    private static int distance(BlockPos first, BlockPos second) {

        return Math.abs(first.getX() - second.getX()) + Math.abs(first.getY() - second.getY())
            + Math.abs(first.getZ() - second.getZ());
    }

    private static boolean clear(WorldGenLevel world, BlockPos from, BlockPos to) {

        for (int[] axes : PATHS) {
            var cursor = from.mutable();
            boolean blocked = false;
            for (int axis : axes) {
                int target = coordinate(to, axis);
                while (coordinate(cursor, axis) != target) {
                    int step = Integer.compare(target, coordinate(cursor, axis));
                    cursor.move(axis == 0 ? step : 0, axis == 1 ? step : 0, axis == 2 ? step : 0);
                    if (!DecorationWorldAccess.safe(world, cursor)) {
                        blocked = true;
                        break;
                    }

                    BlockState state = world.getBlockState(cursor);
                    if (!state.isAir() && !state.is(Blocks.GLOW_LICHEN)
                        && !state.is(Blocks.CAVE_VINES) && !state.is(Blocks.CAVE_VINES_PLANT)) {
                        blocked = true;
                        break;
                    }
                }

                if (blocked) {
                    break;
                }
            }

            if (!blocked) {
                return true;
            }
        }

        return false;
    }

    private static int coordinate(BlockPos position, int axis) {

        if (axis == 0) {
            return position.getX();
        }

        if (axis == 1) {
            return position.getY();
        }

        return position.getZ();
    }

    private static boolean air(WorldGenLevel world, BlockPos position) {

        return DecorationWorldAccess.safe(world, position) && world.getBlockState(position).isAir();
    }

    private static boolean vineCell(long hash, double abundance) {

        double selection = (Math.floorMod(hash, 4) + Math.floorMod(hash >>> 2, 1024) / 1024.0) / 4;
        return selection >= 1 - abundance;
    }

    private static long hash(long seed, BlockPos position) {

        return GenerationSeed.derive(seed, "site", position.getX(), position.getZ()) ^ position.getY() * 0x9e3779b97f4a7c15L;
    }
}
