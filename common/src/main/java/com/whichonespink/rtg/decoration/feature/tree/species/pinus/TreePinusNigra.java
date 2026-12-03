package com.whichonespink.rtg.decoration.feature.tree.species.pinus;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Builds an Austrian pine with a tall stem and rounded foliage clusters on upper branches.
 * Trunk size is the stem height, while crown size is the depth of the branching zone measured down
 * from its top. Branch reach increases towards the bottom of that zone.
 *
 * <p>Short base columns extend into accepted soil or replaceable space. TreeType configures the
 * materials and dimensions, then connects unsupported foliage before committing the TreeCanvas
 * when leaves are enabled.
 */
public class TreePinusNigra extends TreeGenerator {

    protected BlockState trunkLog;

    public TreePinusNigra() {

        super();
    }

    public float estimatedSize() {

        float branchLength = 4f;
        return branchLength * branchLength / 16f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = 4f;
        float extension = 1f;
        return (int) (extension + branchLength);
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        if (!this.isGroundValid(world, pos)) {
            return false;
        }

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        this.trunkLog = this.getTrunkLog(this.logBlock);

        int height = this.trunkSize;
        int leafheight = this.crownSize;
        float branchIncrease = 0.25f;

        for (int i = 0; i <= height; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y + i, z), this.generateFlag);
        }

        buildLeaves(world, rand, x, y + height, z, 2);
        buildTrunk(world, rand, x, y, z);

        int dir = 0, b;
        float xd, yd, bl = 1f;
        for (int j = height; j >= height - leafheight; j--) {
            bl += branchIncrease;
            dir += rand.nextInt(180) + 90;
            dir -= dir > 360 ? 360 : 0;
            xd = (float) Math.cos(dir * Math.PI / 180f);
            yd = (float) Math.sin(dir * Math.PI / 180f);

            for (b = 0; b <= bl; b++) {
                this.placeLogBlock(world, new BlockPos(x + (int) (b * xd), y + j, z + (int) (b * yd)), this.trunkLog, this.generateFlag);
            }

            buildLeaves(world, rand, x, y + j, z, 2);
            buildLeaves(world, rand, x + (int) (b * xd), y + j, z + (int) (b * yd), 2);
        }

        return true;
    }

    @Override
    public void buildLeaves(TreeCanvas world, Random rand, int x, int y, int z, int size) {

        if (!this.noLeaves) {

            int l;
            int t = (int) Math.pow(size, 2);
            for (int i = -size; i <= size; i++) {
                for (int j = -size; j <= size; j++) {
                    for (int k = -size; k <= size; k++) {
                        l = i * i + j * j + k * k;
                        if (l <= t) {
                            if ((l < t / 2 || rand.nextBoolean())) {
                                this.placeLeavesBlock(world, new BlockPos(x + i, y + j, z + k), this.leavesBlock, this.generateFlag);
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    public void buildTrunk(TreeCanvas world, Random rand, int x, int y, int z) {

        int[] offsets = {0, 0, 1, 0, 0, 1, -1, 0, 0, -1};
        for (int i = 0; i < offsets.length; i += 2) {
            int startY = y + rand.nextInt(3);
            if (i == 0) {

                // The centre already has trunk blocks above ground, so only add its buried extension.
                startY = y - 1;
            }

            for (int trunkY = startY; trunkY >= y - 2; trunkY--) {
                BlockPos target = new BlockPos(x + offsets[i], trunkY, z + offsets[i + 1]);
                BlockState state = world.getBlockState(target);
                boolean rootingInSoil = trunkY <= y && world.acceptsGround(state);
                if (!rootingInSoil && !TreeWorldAccess.replaceable(state)) {
                    break;
                }

                placeTrunkBlock(world, target, generateFlag);
            }
        }
    }
}
