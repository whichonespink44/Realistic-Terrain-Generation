package com.whichonespink.rtg.decoration.feature.tree;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Provides shared materials, dimensions and placement helpers for buffered tree geometry.
 *
 * <p>Species subclasses generate into TreeCanvas rather than writing directly to the world. The caller owns
 * the canvas and decides whether to commit it. Ground checks use the canvas predicate, and the leaf helper
 * honours noLeaves without preventing log placement.
 *
 * <p>Instances hold mutable generation settings and may also carry species-specific working state. TreeType
 * normally creates a fresh generator for each attempt, configures it, then runs the geometry.
 */
public abstract class TreeGenerator {

    protected BlockState logBlock = Blocks.OAK_LOG.defaultBlockState(), branchBlock = Blocks.OAK_WOOD.defaultBlockState(), leavesBlock = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
    protected int trunkSize = 5, crownSize = 15, trunkReserve = 0, generateFlag = 2;
    protected boolean noLeaves = false;
    protected float trunkProportionVariability = .25f, lowestVariableTrunkProportion = .2f;

    public TreeGenerator() {

    }

    public TreeGenerator(TreeGenerator t) {

        logBlock = t.logBlock;
        branchBlock = t.branchBlock;
        leavesBlock = t.leavesBlock;
        trunkSize = t.trunkSize;
        crownSize = t.crownSize;
    }

    public abstract boolean generate(TreeCanvas world, Random rand, BlockPos pos);

    public float estimatedSize() {

        return 1;
    }

    public int furthestLikelyExtension() {

        return 14;
    }

    public TreeGenerator setCrownSize(int size) {

        crownSize = size;
        return this;
    }

    public TreeGenerator setTrunkSize(int size) {

        trunkSize = size;
        return this;
    }

    public TreeGenerator setLogBlock(BlockState blockState) {

        logBlock = blockState;
        return this;
    }

    public TreeGenerator setBranchBlock(BlockState blockState) {

        branchBlock = blockState;
        return this;
    }

    public TreeGenerator setLeavesBlock(BlockState blockState) {

        leavesBlock = blockState;
        return this;
    }

    public TreeGenerator setNoLeaves(boolean b) {

        noLeaves = b;
        return this;
    }

    protected BlockState getTrunkLog(BlockState blockState) {

        return blockState;
    }

    protected boolean isGroundValid(TreeCanvas canvas, BlockPos position) {

        return canvas.acceptsGround(canvas.getBlockState(position.below()));
    }

    protected boolean isGroundValid(TreeCanvas canvas, List<BlockPos> ps) {

        for (var position : ps) {
            if (!isGroundValid(canvas, position) && !canvas.acceptsGround(canvas.getBlockState(position.below(2)))) {
                return false;
            }
        }

        return true;
    }

    protected boolean placeLogBlock(TreeCanvas canvas, BlockPos position, BlockState blockState, int flag) {

        return canvas.put(position, blockState);
    }

    protected boolean placeLeavesBlock(TreeCanvas canvas, BlockPos position, BlockState blockState, int flag) {

        return noLeaves || canvas.put(position, blockState);
    }

    protected boolean placeTrunkBlock(TreeCanvas canvas, BlockPos position, int flag) {

        return canvas.put(position, logBlock);
    }

    protected void setBlockAndNotifyAdequately(TreeCanvas canvas, BlockPos position, BlockState blockState) {

        canvas.put(position, blockState);
    }

    public void buildTrunk(TreeCanvas canvas, Random random, int x, int y, int z) {

        int h = (int) Math.floor(trunkSize / 4f) - 2 + random.nextInt(4);
        if (h <= 0) {
            return;
        }

        for (int i = -1; i < h; i++) {
            canvas.putRoot(new BlockPos(x, y + i, z), logBlock);
        }
    }

    public void buildBranch(TreeCanvas canvas, Random random, int x, int y, int z, int dx, int dz, int length, int leaves) {

    }

    public void buildLeaves(TreeCanvas canvas, int x, int y, int z) {

    }

    public void buildLeaves(TreeCanvas canvas, Random random, int x, int y, int z, int size) {

    }

    public static class FractionalBlockPos {

        public double x, y, z;

        public FractionalBlockPos(BlockPos position) {

            x = position.getX() + .5;
            y = position.getY() + .5;
            z = position.getZ() + .5;
        }

        public FractionalBlockPos(FractionalBlockPos p) {

            x = p.x;
            y = p.y;
            z = p.z;
        }

        public BlockPos location() {

            return BlockPos.containing(Math.floor(x), (int) y, Math.floor(z));
        }
    }
}
