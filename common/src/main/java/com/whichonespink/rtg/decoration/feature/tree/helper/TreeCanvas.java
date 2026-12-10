package com.whichonespink.rtg.decoration.feature.tree.helper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CreakingHeartBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.CreakingHeartState;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;

/**
 * Buffers one tree attempt so geometry can be checked before any world blocks are written.
 * Reads see planned blocks first, then the world through TreeWorldAccess. Bounds violations or an
 * exceeded block budget invalidate the attempt, and foliage can't overwrite protected trunk blocks.
 *
 * <p>Commit checks every planned position for replacement conflicts, then updates leaf distances and
 * writes the buffer. Rejected geometry leaves the world untouched. This isn't a rollback transaction
 * for failures during the writes themselves.
 *
 * <p>A geometry-only plan has no world. It supplies synthetic ground and air for shape generation,
 * and exports blocks for the Socotra placement path instead of committing directly.
 */
public final class TreeCanvas {

    private final WorldGenLevel world;
    private final BlockPos origin;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private boolean invalid;
    private final int blockLimit;
    private java.util.function.Predicate<BlockState> ground = TreeWorldAccess::soil;

    public void groundPredicate(java.util.function.Predicate<BlockState> value) {

        ground = value;
    }

    public boolean acceptsGround(BlockState state) {

        return ground.test(state);
    }

    private Block protectedTrunk, crownMaterial;

    public void protectTrunkMaterial(Block trunk, Block crown) {

        protectedTrunk = trunk;
        crownMaterial = crown;
    }

    private final int radius;
    private final int depth, top;
    private final Set<BlockPos> roots = new HashSet<>();

    public TreeCanvas(WorldGenLevel world, BlockPos origin) {

        this(world, origin, 14);
    }

    public TreeCanvas(WorldGenLevel world, BlockPos origin, int radius) {

        this(world, origin, radius, 3, 60);
    }

    public TreeCanvas(WorldGenLevel world, BlockPos origin, int radius, int depth, int top) {

        this(world, origin, radius, depth, top, 16000);
    }

    public TreeCanvas(WorldGenLevel world, BlockPos origin, int radius, int depth, int top, int blockLimit) {

        if (blockLimit < 1 || blockLimit > 32000) {
            throw new IllegalArgumentException("Tree block limit");
        }

        this.blockLimit = blockLimit;
        if (radius < 1 || radius > 48) {
            throw new IllegalArgumentException("Tree radius");
        }

        this.world = world;
        this.origin = origin;
        this.radius = radius;
        this.depth = depth;
        this.top = top;
    }

    public boolean safe(BlockPos position) {

        return Math.abs(position.getX() - origin.getX()) <= radius && Math.abs(
            position.getZ() - origin.getZ()) <= radius && position.getY() >= origin.getY() - depth && position.getY() <= origin.getY() + top && (world == null || TreeWorldAccess.safe(
            world, position));
    }

    public boolean acceptTarget(BlockPos position) {

        if (!safe(position)) {
            invalid = true;
            return false;
        }

        return true;
    }

    public BlockState getBlockState(BlockPos position) {

        if (blocks.containsKey(position)) {
            return blocks.get(position);
        }

        return originalBlockState(position);
    }

    public BlockState originalBlockState(BlockPos position) {

        if (world == null) {
            return position.getY() < origin.getY() ? Blocks.MYCELIUM.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        return TreeWorldAccess.state(world, position);
    }

    /**
     * Creates a Socotra geometry plan with synthetic mycelium below the origin and air above it.
     */
    public static TreeCanvas plan(BlockPos origin, int radius) {

        TreeCanvas canvas = new TreeCanvas(null, origin, radius, 3, 60, 32000);
        canvas.groundPredicate(TreeType.SOCOTRA::acceptsGround);
        return canvas;
    }

    public Map<BlockPos, BlockState> plannedBlocks() {

        if (world != null || invalid) {
            throw new IllegalStateException("Invalid geometry-only tree plan");
        }

        return Map.copyOf(blocks);
    }

    public boolean put(BlockPos position, BlockState blockState) {

        if (!safe(position) || (blocks.size() >= blockLimit && !blocks.containsKey(position))) {
            invalid = true;
            return false;
        }

        if (crownMaterial != null && blockState.is(crownMaterial) && getBlockState(position).is(protectedTrunk)) {
            return true;
        }

        if (blockState.is(BlockTags.LEAVES) && getBlockState(position).is(BlockTags.LOGS)) {
            return true;
        }

        blocks.put(position.immutable(), blockState);
        return true;
    }

    public boolean putRoot(BlockPos position, BlockState state) {

        roots.add(position.immutable());
        return put(position, state);
    }

    public void placeSupportedCocoa(BlockPos position) {

        if (!getBlockState(position).isAir()) {
            return;
        }

        for (var direction : Direction.Plane.HORIZONTAL) {
            if (getBlockState(position.relative(direction)).is(Blocks.JUNGLE_LOG)) {
                put(position, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, direction).setValue(CocoaBlock.AGE,
                    2));
                return;
            }
        }
    }

    /**
     * Covers exposed log ends on marked roots and continuous columns around the tree base.
     * Detached low branches are excluded unless explicitly marked as roots. The replacement wood
     * retains the original axis where supported.
     */
    public void coverExposedBaseEnds(Block log, Block wood, int trunkHeight) {

        var candidates = new HashSet<BlockPos>(roots);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var base = origin.offset(dx, 0, dz);
                if (!blocks.getOrDefault(base, Blocks.AIR.defaultBlockState()).is(log)) {
                    continue;
                }

                for (int y = 0; y < trunkHeight; y++) {
                    var position = base.above(y);
                    if (!blocks.getOrDefault(position, Blocks.AIR.defaultBlockState()).is(log)) {
                        break;
                    }

                    candidates.add(position);
                }

                for (int y = 1; y <= 3; y++) {
                    var position = base.below(y);
                    if (!blocks.getOrDefault(position, Blocks.AIR.defaultBlockState()).is(log)) {
                        break;
                    }

                    candidates.add(position);
                }
            }
        }

        for (var position : candidates) {
            var state = blocks.get(position);
            if (state == null || !state.is(log)) {
                continue;
            }

            Direction.Axis axis;
            if (state.hasProperty(RotatedPillarBlock.AXIS)) {
                axis = state.getValue(RotatedPillarBlock.AXIS);
            }
            else {
                axis = Direction.Axis.Y;
            }

            var direction = Direction.fromAxisAndDirection(axis,
                Direction.AxisDirection.POSITIVE);
            if (exposedEnd(position.relative(direction)) || exposedEnd(position.relative(direction.getOpposite()))) {
                var bark = wood.defaultBlockState();
                if (bark.hasProperty(RotatedPillarBlock.AXIS)) {
                    bark = bark.setValue(RotatedPillarBlock.AXIS, axis);
                }

                blocks.put(position, bark);
            }
        }
    }

    private boolean exposedEnd(BlockPos position) {

        var state = getBlockState(position);
        return state.isAir() || state.is(BlockTags.LEAVES) || state.canBeReplaced();
    }

    public int size() {

        return blocks.size();
    }

    private void updateLeafDistances() {

        // Initialize natural leaves, then propagate the same six-neighbor log distance as vanilla.
        var queue = new ArrayDeque<BlockPos>();
        for (var entry : blocks.entrySet()) {
            if (entry.getValue().is(BlockTags.LOGS)) {
                queue.add(entry.getKey());
            }
            else if (entry.getValue().hasProperty(LeavesBlock.DISTANCE)) {
                entry.setValue(entry.getValue().setValue(LeavesBlock.DISTANCE, 7));
            }
        }

        while (!queue.isEmpty()) {
            var position = queue.removeFirst();
            var state = blocks.get(position);
            int next = state.is(BlockTags.LOGS) ? 1 : state.getValue(LeavesBlock.DISTANCE) + 1;
            if (next >= 7) {
                continue;
            }

            for (var direction : Direction.values()) {
                var neighborPosition = position.relative(direction);
                var leaf = blocks.get(neighborPosition);
                if (leaf != null && leaf.hasProperty(LeavesBlock.DISTANCE) && leaf.getValue(
                    LeavesBlock.DISTANCE) > next) {
                    blocks.put(neighborPosition, leaf.setValue(LeavesBlock.DISTANCE, next));
                    queue.add(neighborPosition);
                }
            }
        }
    }

    /**
     * Trim unsupported hanging ends rather than making natural willow leaves permanently non-decaying.
     */
    public void trimUnsupportedLeaves() {

        updateLeafDistances();
        blocks.entrySet().removeIf(
            entry -> entry.getValue().hasProperty(LeavesBlock.DISTANCE) && entry.getValue().getValue(LeavesBlock.DISTANCE) == 7);
    }

    /**
     * Connect sparse leaf clusters to nearby logs without moving their tips or adding wood.
     */
    public void connectUnsupportedLeaves(BlockState foliage) {

        if (!foliage.hasProperty(LeavesBlock.DISTANCE)) {
            return;
        }

        updateLeafDistances();
        var logs = blocks.entrySet().stream().filter(entry -> entry.getValue().is(BlockTags.LOGS)).map(
            Map.Entry::getKey).toList();
        var leaves = blocks.entrySet().stream().filter(e -> e.getValue().is(foliage.getBlock())).map(
            Map.Entry::getKey).toList();
        int[][] orders = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        for (var leaf : leaves) {
            if (blocks.get(leaf).getValue(LeavesBlock.DISTANCE) < 7) {
                continue;
            }

            List<BlockPos> best = null;
            for (var log : logs) {
                if (leaf.distManhattan(log) > 6) {
                    continue;
                }

                for (var order : orders) {
                    var path = new ArrayList<BlockPos>();
                    var pos = leaf;
                    boolean valid = true;
                    for (int axis : order) {
                        int delta;
                        if (axis == 0) {
                            delta = log.getX() - pos.getX();
                        }
                        else if (axis == 1) {
                            delta = log.getY() - pos.getY();
                        }
                        else {
                            delta = log.getZ() - pos.getZ();
                        }

                        for (int i = 0; i < Math.abs(delta); i++) {
                            int sign = Integer.signum(delta);
                            pos = pos.offset(axis == 0 ? sign : 0, axis == 1 ? sign : 0, axis == 2 ? sign : 0);
                            var state = getBlockState(pos);
                            if (state.isAir()) {
                                if (!safe(pos)) {
                                    valid = false;
                                }

                                path.add(pos);
                            }
                            else if (!state.is(BlockTags.LOGS) && !state.hasProperty(LeavesBlock.DISTANCE)) {
                                valid = false;
                            }
                        }
                    }

                    if (valid && (best == null || path.size() < best.size())) {
                        best = path;
                    }
                }
            }

            if (best != null) {
                for (var position : best) {
                    put(position, foliage);
                }

                updateLeafDistances();
            }
        }
    }

    public void removeFoliage(Block foliage) {

        blocks.entrySet().removeIf(entry -> entry.getValue().is(foliage) || entry.getValue().is(Blocks.COCOA));
    }

    public void addCreakingHeart(Random random) {

        // Vanilla selects the heart-bearing pale oak feature for ten percent of attempts.
        if (random.nextFloat() >= .1F) {
            return;
        }

        var candidates = new ArrayList<BlockPos>();
        for (var entry : blocks.entrySet()) {
            if (!entry.getValue().is(BlockTags.PALE_OAK_LOGS)) {
                continue;
            }

            boolean enclosed = true;
            for (Direction direction : Direction.values()) {
                var neighbor = blocks.get(entry.getKey().relative(direction));
                if (neighbor == null || !neighbor.is(BlockTags.PALE_OAK_LOGS)
                    || direction.getAxis() == Direction.Axis.Y
                    && neighbor.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) {
                    enclosed = false;
                    break;
                }
            }

            if (enclosed) {
                candidates.add(entry.getKey());
            }
        }

        if (candidates.isEmpty() && prepareHeartFlare()) {
            candidates.add(origin.above());
        }

        if (!candidates.isEmpty()) {
            var position = candidates.get(random.nextInt(candidates.size()));
            blocks.put(position, Blocks.CREAKING_HEART.defaultBlockState()
                .setValue(CreakingHeartBlock.STATE, CreakingHeartState.DORMANT)
                .setValue(CreakingHeartBlock.NATURAL, true));
        }
    }

    private boolean prepareHeartFlare() {

        for (int y = 0; y <= 2; y++) {
            var trunk = blocks.get(origin.above(y));
            if (trunk == null || !trunk.is(BlockTags.PALE_OAK_LOGS)
                || trunk.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) {
                return false;
            }
        }

        var flare = new LinkedHashMap<BlockPos, BlockState>();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var foot = origin.relative(direction);
            if (!safe(foot.below())) {
                return false;
            }

            var root = blocks.get(foot.below());
            if (!acceptsGround(getBlockState(foot.below()))
                && (root == null || !root.is(BlockTags.PALE_OAK_LOGS))) {
                return false;
            }

            for (int y = 0; y <= 2; y++) {
                var position = foot.above(y);
                if (!safe(position)) {
                    return false;
                }

                var current = getBlockState(position);
                if (!current.isAir() && !current.is(BlockTags.PALE_OAK_LOGS)) {
                    return false;
                }

                flare.put(position, Blocks.PALE_OAK_WOOD.defaultBlockState());
            }
        }

        if (blocks.size() + flare.size() > blockLimit) {
            return false;
        }

        blocks.putAll(flare);
        return true;
    }

    public boolean commit() {

        if (world == null) {
            throw new IllegalStateException("A geometry-only plan cannot commit directly");
        }

        if (invalid || blocks.isEmpty()) {
            com.whichonespink.rtg.Rtg.LOGGER.debug("Rejected tree bounds/empty at {}", origin);
            return false;
        }

        for (var entry : blocks.entrySet()) {
            var old = TreeWorldAccess.state(world, entry.getKey());
            boolean root = (entry.getValue().is(BlockTags.LOGS) || (protectedTrunk != null && entry.getValue().is(
                protectedTrunk))) && entry.getKey().getY() <= origin.getY() && acceptsGround(old);
            boolean waterRoot = roots.contains(entry.getKey()) && entry.getValue().is(Blocks.MANGROVE_ROOTS)
                && old.is(Blocks.WATER) && old.getFluidState().is(FluidTags.WATER);
            boolean muddyRoot = roots.contains(entry.getKey()) && entry.getValue().is(Blocks.MUDDY_MANGROVE_ROOTS)
                && (acceptsGround(old) || (old.is(Blocks.WATER) && old.getFluidState().is(FluidTags.WATER)));
            if (!root && !waterRoot && !muddyRoot && !TreeWorldAccess.replaceable(old)) {
                com.whichonespink.rtg.Rtg.LOGGER.debug("Tree conflict at {}: {} over {}", entry.getKey(), entry.getValue(),
                    old);
                return false;
            }
        }

        updateLeafDistances();
        for (var e : blocks.entrySet()) {
            world.setBlock(e.getKey(), e.getValue(), 2);
        }

        return true;
    }
}
