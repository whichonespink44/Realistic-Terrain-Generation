package com.whichonespink.rtg.decoration.feature.tree.species.quercus;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Random;

import com.google.common.collect.Lists;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the small oak form from foliage nodes joined to a central trunk by sloping log branches.
 *
 * <p>Candidate leaf nodes and their connecting paths are checked before placement. Leaf clusters use stacked
 * rounded layers, and branch logs are oriented along their dominant horizontal direction. All writes go
 * through TreeCanvas, leaving the final commit to the caller.
 *
 * <p>Generation seeds a private Random from one draw of the supplied random source. Height and foliage state
 * are retained on the instance during the attempt, so TreeType supplies a fresh generator for each tree.
 */
public class TreeQuercusRobur extends TreeGenerator {

    int heightLimit;
    int height;
    double heightAttenuation = 0.618D;
    double branchSlope = 0.381D;
    double scaleWidth = 1.0D;
    double leafDensity = 1.0D;
    int trunkSize = 1;
    int heightLimitLimit = 12;

    int leafDistanceLimit = 4;
    List<TreeQuercusRobur.FoliageCoordinates> foliageLocations;
    private Random rand;
    private WeakReference<TreeCanvas> worldReference;
    private BlockPos basePos = BlockPos.ZERO;

    public TreeQuercusRobur() {

        super();

        this.setLogBlock(Blocks.OAK_LOG.defaultBlockState());
        this.setLeavesBlock(Blocks.OAK_LEAVES.defaultBlockState());
        this.trunkSize = 4;
        this.crownSize = 8;
    }

    public float estimatedSize() {

        float branchLength = this.crownSize / 4 + 2;

        return branchLength * branchLength / 16f;
    }

    @Override
    public int furthestLikelyExtension() {

        int branchLength = this.crownSize / 2 + 2;
        return branchLength;
    }

    @Override
    public TreeGenerator setTrunkSize(int size) {

        this.trunkSize = size;
        return super.setTrunkSize(size);
    }

    private TreeCanvas world() {

        return worldReference.get();
    }

    void generateLeafNodeList() {

        this.heightLimit = this.trunkSize + this.crownSize;

        this.height = (int) ((double) this.heightLimit * this.heightAttenuation);

        if (this.height >= this.heightLimit) {
            this.height = this.heightLimit - 1;
        }

        int i = (int) (1.382D + Math.pow(this.leafDensity * (double) this.heightLimit / 13.0D, 2.0D));

        if (i < 1) {
            i = 1;
        }

        int j = this.basePos.getY() + this.height;
        int k = this.heightLimit - this.leafDistanceLimit;
        this.foliageLocations = Lists.newArrayList();
        this.foliageLocations.add(new TreeQuercusRobur.FoliageCoordinates(this.basePos.above(k), j));

        for (; k >= 0; --k) {
            float f = this.layerSize(k);

            if (f >= 0.0F) {
                for (int l = 0; l < i; ++l) {
                    double d0 = this.scaleWidth * (double) f * ((double) this.rand.nextFloat() + 0.328D);
                    double d1 = (double) (this.rand.nextFloat() * 2.0F) * Math.PI;
                    double d2 = d0 * Math.sin(d1) + 0.5D;
                    double d3 = d0 * Math.cos(d1) + 0.5D;
                    BlockPos blockpos = offset(this.basePos, d2, (double) (k - 1), d3);
                    BlockPos blockpos1 = blockpos.above(this.leafDistanceLimit);

                    if (this.checkBlockLine(blockpos, blockpos1) == -1) {
                        int i1 = this.basePos.getX() - blockpos.getX();
                        int j1 = this.basePos.getZ() - blockpos.getZ();
                        double d4 = (double) blockpos.getY() - Math.sqrt((double) (i1 * i1 + j1 * j1)) * this.branchSlope;
                        int k1 = d4 > (double) j ? j : (int) d4;
                        BlockPos blockpos2 = new BlockPos(this.basePos.getX(), k1, this.basePos.getZ());

                        if (this.checkBlockLine(blockpos2, blockpos) == -1) {
                            this.foliageLocations.add(new TreeQuercusRobur.FoliageCoordinates(blockpos, blockpos2.getY()));
                        }
                    }
                }
            }
        }
    }

    void func_181631_a(BlockPos p_181631_1_, float p_181631_2_, BlockState p_181631_3) {

        int i = (int) ((double) p_181631_2_ + 0.618D);

        if (this.world() == null) {
            return;
        }

        for (int j = -i; j <= i; ++j) {
            for (int k = -i; k <= i; ++k) {
                if (Math.pow((double) Math.abs(j) + 0.5D, 2.0D) + Math.pow((double) Math.abs(k) + 0.5D, 2.0D) <= (double) (p_181631_2_ * p_181631_2_)) {
                    BlockPos blockpos = p_181631_1_.offset(j, 0, k);
                    if ((blockpos) == null) {
                        return;
                    }

                    BlockState state = this.world().getBlockState(blockpos);

                    if (state.isAir() || state.is(BlockTags.LEAVES)) {
                        this.placeLeavesBlock(world(), blockpos, this.leavesBlock, this.generateFlag);

                    }
                }
            }
        }
    }

    float layerSize(int p_76490_1_) {

        if ((float) p_76490_1_ < (float) this.heightLimit * 0.3F) {
            return -1.0F;
        }
        else {
            float f = (float) this.heightLimit / 2.0F;
            float f1 = f - (float) p_76490_1_;
            float f2 = Mth.sqrt(f * f - f1 * f1);

            if (f1 == 0.0F) {
                f2 = f;
            }
            else if (Math.abs(f1) >= f) {
                return 0.0F;
            }

            return f2 * 0.5F;
        }
    }

    float leafSize(int p_76495_1_) {

        return p_76495_1_ >= 0 && p_76495_1_ < this.leafDistanceLimit ? (p_76495_1_ != 0 && p_76495_1_ != this.leafDistanceLimit - 1 ? 3.0F : 2.0F) : -1.0F;
    }

    void generateLeafNode(BlockPos pos) {

        for (int i = 0; i < this.leafDistanceLimit; ++i) {
            this.func_181631_a(pos.above(i), this.leafSize(i), this.leavesBlock);
        }
    }

    void func_175937_a(BlockPos p_175937_1_, BlockPos p_175937_2_, BlockState p_175937_3) {

        if (this.world() == null) {
            return;
        }

        BlockPos blockpos = p_175937_2_.offset(-p_175937_1_.getX(), -p_175937_1_.getY(), -p_175937_1_.getZ());
        int i = this.getGreatestDistance(blockpos);
        float f = (float) blockpos.getX() / (float) i;
        float f1 = (float) blockpos.getY() / (float) i;
        float f2 = (float) blockpos.getZ() / (float) i;

        for (int j = 0; j <= i; ++j) {
            BlockPos blockpos1 = offset(p_175937_1_, (double) (0.5F + (float) j * f), (double) (0.5F + (float) j * f1), (double) (0.5F + (float) j * f2));
            Direction.Axis blocklog$enumaxis = this.func_175938_b(p_175937_1_, blockpos1);
            if (this.world().acceptTarget(blockpos1)) {
                this.setBlockAndNotifyAdequately(this.world(), blockpos1, p_175937_3.setValue(RotatedPillarBlock.AXIS, blocklog$enumaxis));
            }
        }
    }

    private int getGreatestDistance(BlockPos posIn) {

        int i = Mth.abs(posIn.getX());
        int j = Mth.abs(posIn.getY());
        int k = Mth.abs(posIn.getZ());
        return k > i && k > j ? k : (j > i ? j : i);
    }

    private Direction.Axis func_175938_b(BlockPos p_175938_1_, BlockPos p_175938_2_) {

        Direction.Axis blocklog$enumaxis = Direction.Axis.Y;
        int i = Math.abs(p_175938_2_.getX() - p_175938_1_.getX());
        int j = Math.abs(p_175938_2_.getZ() - p_175938_1_.getZ());
        int k = Math.max(i, j);

        if (k > 0) {
            if (i == k) {
                blocklog$enumaxis = Direction.Axis.X;
            }
            else if (j == k) {
                blocklog$enumaxis = Direction.Axis.Z;
            }
        }

        return blocklog$enumaxis;
    }

    void generateLeaves() {

        for (TreeQuercusRobur.FoliageCoordinates worldgenbigtree$foliagecoordinates : this.foliageLocations) {
            this.generateLeafNode(worldgenbigtree$foliagecoordinates);
        }
    }

    boolean leafNodeNeedsBase(int p_76493_1_) {

        return (double) p_76493_1_ >= (double) this.heightLimit * 0.2D;
    }

    void generateTrunk() {

        BlockPos blockpos = this.basePos;
        BlockPos blockpos1 = this.basePos.above(this.height);
        BlockState block = this.logBlock;
        this.func_175937_a(blockpos, blockpos1, block);

        if (this.trunkSize == 2) {
            this.func_175937_a(blockpos.east(), blockpos1.east(), block);
            this.func_175937_a(blockpos.east().south(), blockpos1.east().south(), block);
            this.func_175937_a(blockpos.south(), blockpos1.south(), block);
        }
    }

    void generateLeafNodeBases() {

        for (TreeQuercusRobur.FoliageCoordinates worldgenbigtree$foliagecoordinates : this.foliageLocations) {
            int i = worldgenbigtree$foliagecoordinates.func_177999_q();
            BlockPos blockpos = new BlockPos(this.basePos.getX(), i, this.basePos.getZ());

            if (!blockpos.equals(worldgenbigtree$foliagecoordinates) && this.leafNodeNeedsBase(i - this.basePos.getY())) {
                this.func_175937_a(blockpos, worldgenbigtree$foliagecoordinates, this.logBlock);
            }
        }
    }

    int checkBlockLine(BlockPos posOne, BlockPos posTwo) {

        BlockPos blockpos = posTwo.offset(-posOne.getX(), -posOne.getY(), -posOne.getZ());
        int i = this.getGreatestDistance(blockpos);
        float f = (float) blockpos.getX() / (float) i;
        float f1 = (float) blockpos.getY() / (float) i;
        float f2 = (float) blockpos.getZ() / (float) i;

        if (i == 0) {
            return -1;
        }
        else {
            for (int j = 0; j <= i; ++j) {
                BlockPos blockpos1 = offset(posOne, (double) (0.5F + (float) j * f), (double) (0.5F + (float) j * f1), (double) (0.5F + (float) j * f2));

                if (!this.isReplaceable(blockpos1)) {

                    String replaceBlock = world().getBlockState(blockpos1).getBlock().toString();

                    return j;
                }
            }

            return -1;
        }
    }

    public void func_175904_e() {

        this.leafDistanceLimit = 5;
    }

    @Override
    public boolean generate(TreeCanvas worldIn, Random rand, BlockPos position) {

        worldReference = new WeakReference<>(worldIn);
        this.basePos = position;
        this.rand = new Random(rand.nextLong());

        int x = position.getX();
        int y = position.getY();
        int z = position.getZ();

        if (!this.isGroundValid(world(), position)) {
            return false;
        }

        if (this.heightLimit == 0) {
            this.heightLimit = 5 + this.rand.nextInt(this.heightLimitLimit);
        }

        if (!this.validTreeLocation()) {
            return false;
        }
        else {

            this.generateLeafNodeList();
            this.generateTrunk();
            this.generateLeaves();
            this.generateLeafNodeBases();
            return true;
        }
    }

    private boolean validTreeLocation() {

        BlockPos down = this.basePos.below();
        BlockState state = this.world().getBlockState(down);
        boolean isSoil = TreeWorldAccess.soil(state);

        if (!isSoil) {

            return false;
        }
        else {
            int i = this.checkBlockLine(this.basePos, this.basePos.above(this.heightLimit - 1));

            if (i == -1) {
                return true;
            }
            else if (i < 6) {

                return false;
            }
            else {
                this.heightLimit = i;
                return true;
            }
        }
    }

    private boolean isReplaceable(BlockPos pos) {

        TreeCanvas world = world();
        BlockState state = world.getBlockState(pos);
        return state.isAir()
            || state.is(BlockTags.LEAVES)
            || state.getBlock() instanceof SaplingBlock
            || state.is(BlockTags.LOGS);
    }

    private static BlockPos offset(BlockPos position, double x, double y, double z) {

        return BlockPos.containing(position.getX() + x, position.getY() + y, position.getZ() + z);
    }

    static class FoliageCoordinates extends BlockPos {

        private final int field_178000_b;

        public FoliageCoordinates(BlockPos p_i45635_1_, int p_i45635_2_) {

            super(p_i45635_1_.getX(), p_i45635_1_.getY(), p_i45635_1_.getZ());
            this.field_178000_b = p_i45635_2_;
        }

        public int func_177999_q() {

            return this.field_178000_b;
        }
    }
}
