package com.whichonespink.rtg.decoration.feature.tree.species.rhizophora;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a mangrove with a central stem, three descending roots and a variable number of upper branches.
 * Crown size sets the stem's upper branch origin. Trunk size controls the root junction and reach,
 * rather than adding a separate bare section beneath the crown.
 *
 * <p>TreeType can configure root height and upper branch length through RootedTreeSettings. Root
 * positions are marked in TreeCanvas, and the caller handles final validation and world writes.
 */
public class TreeRhizophoraMucronata extends TreeGenerator {

    protected int minBranches;
    protected int maxBranches;
    protected float branchLength;
    protected float verStart;
    protected float verRand;
    protected BlockState trunkLog;

    public TreeRhizophoraMucronata(int minBranches, int maxBranches, float branchLength, float verStart, float verRand) {

        this();

        this.minBranches = minBranches;
        this.maxBranches = maxBranches;
        this.branchLength = branchLength;
        this.verStart = verStart;
        this.verRand = verRand;
    }

    public TreeRhizophoraMucronata() {

        super();

        this.minBranches = 3;
        this.maxBranches = 4;
        this.branchLength = 13f;
        this.verStart = 0.32f;
        this.verRand = 0.1f;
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

        int branch = this.minBranches + rand.nextInt(this.maxBranches - this.minBranches + 1);

        for (int i = y; i < y + this.crownSize; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, i, z), this.generateFlag);
        }

        if (this.trunkSize > 0) {
            for (int k = 0; k < 3; k++) {
                generateBranch(world, rand, x, y + this.trunkSize, z, (120 * k) - 40 + rand.nextInt(80), 1.6f + rand.nextFloat() * 0.1f, this.trunkSize * 2f, 1f, true);
            }
        }

        float horDir, verDir;
        int eX, eY, eZ;
        for (int j = 0; j < branch; j++) {
            horDir = (120 * j) - 60 + rand.nextInt(120);
            verDir = verStart + rand.nextFloat() * verRand;
            generateBranch(world, rand, x, y + this.crownSize, z, horDir, verDir, branchLength, 1f, false);

            eX = x + (int) (Math.cos(horDir * Math.PI / 180D) * verDir * branchLength);
            eZ = z + (int) (Math.sin(horDir * Math.PI / 180D) * verDir * branchLength);
            eY = y + this.crownSize + (int) ((1f - verDir) * branchLength);

            generateLeaves(world, rand, eX, eY, eZ, 4f, 1.2f);
        }


        return true;
    }

    /*
     * Horizontal direction is in degrees. Vertical direction is zero for upward growth,
     * one for horizontal growth and greater than one for descending roots.
     */
    public void generateBranch(TreeCanvas world, Random rand, double x, double y, double z, double horDir, float verDir, float length, float speed, boolean isTrunk) {

        if (verDir < 0f) {
            verDir = -verDir;
        }

        float c = 0f;
        float velY = 1f - verDir;

        if (verDir > 1f) {
            verDir = 1f - (verDir - 1f);
        }

        float velX = (float) Math.cos(horDir * Math.PI / 180D) * verDir;
        float velZ = (float) Math.sin(horDir * Math.PI / 180D) * verDir;

        while (c < length) {

            if (isTrunk) {
                world.putRoot(new BlockPos((int) x, (int) y, (int) z), this.trunkLog);
            }
            else {
                boolean result = this.placeLogBlock(world, new BlockPos((int) x, (int) y, (int) z), this.logBlock, this.generateFlag);
            }

            x += velX;
            y += velY;
            z += velZ;

            c += speed;
        }
    }

    public void generateLeaves(TreeCanvas world, Random rand, int x, int y, int z, float size, float width) {

        float dist;
        int i, j, k, s = (int) (size - 1f), w = (int) ((size - 1f) * width);
        for (i = -w; i <= w; i++) {
            for (j = -s; j <= s; j++) {
                for (k = -w; k <= w; k++) {
                    dist = Math.abs((float) i / width) + (float) Math.abs(j) + Math.abs((float) k / width);
                    if (dist <= size - 0.5f || (dist <= size && rand.nextBoolean())) {
                        if (dist < 0.6f) {
                            this.placeLogBlock(world, new BlockPos(x + i, y + j, z + k), this.logBlock, this.generateFlag);
                        }

                        if (!this.noLeaves) {
                            this.placeLeavesBlock(world, new BlockPos(x + i, y + j, z + k), this.leavesBlock, this.generateFlag);
                        }
                    }
                }
            }
        }
    }
}
