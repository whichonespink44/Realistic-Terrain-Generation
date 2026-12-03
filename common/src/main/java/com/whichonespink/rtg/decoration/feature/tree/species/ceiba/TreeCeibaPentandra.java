package com.whichonespink.rtg.decoration.feature.tree.species.ceiba;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a silk-cotton tree with descending roots, a raised central trunk and leafy upper branches.
 * Trunk size sets the root junction height, while crown size sets the upper branch origin above the
 * base. Branch length and slope then carry the crown beyond that height.
 *
 * <p>TreeType can supply RootedTreeSettings independently of the usual trunk-share control. Roots are
 * marked in TreeCanvas, and the caller validates and commits the completed geometry.
 */
public class TreeCeibaPentandra extends TreeGenerator {

    protected float length;
    protected int branch;
    protected float verStart;
    protected float verRand;
    protected BlockState trunkLog;

    public TreeCeibaPentandra() {

        super();

        this.length = 5f;
        this.branch = 3;
        this.verStart = 0.32f;
        this.verRand = 0.1f;
    }

    public TreeCeibaPentandra(float length, int branch, float verStart, float verRand) {

        this();

        this.length = length;
        this.branch = branch;
        this.verStart = verStart;
        this.verRand = verRand;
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

        for (int i = y + this.trunkSize; i < y + this.crownSize; i++) {

            // A blocked central trunk rejects the entire attempt.
            if (!this.placeTrunkBlock(world, new BlockPos(x, i, z), this.generateFlag)) {
                return false;
            }
        }

        if (this.trunkSize > 0) {
            for (int k = 0; k < 3; k++) {
                generateBranch(world, rand, x, y + this.trunkSize, z, (120 * k) - 40 + rand.nextInt(80), 1.6f + rand.nextFloat() * 0.1f, this.trunkSize * 1.7f, 1f, true);
            }
        }

        float horDir, verDir;
        int eX, eY, eZ;
        for (int j = 0; j < branch; j++) {
            horDir = (120 * j) - 60 + rand.nextInt(120);
            verDir = verStart + rand.nextFloat() * verRand;
            generateBranch(world, rand, x, y + this.crownSize, z, horDir, verDir, length, 1f, false);

            eX = x + (int) (Math.cos(horDir * Math.PI / 180D) * verDir * length);
            eZ = z + (int) (Math.sin(horDir * Math.PI / 180D) * verDir * length);
            eY = y + this.crownSize + (int) ((1f - verDir) * length);

            for (int m = 0; m < 1; m++) {
                generateLeaves(world, rand, eX, eY, eZ, 4f, 1.3f);
            }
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
                this.placeLogBlock(world, new BlockPos((int) x, (int) y, (int) z), this.logBlock, this.generateFlag);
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

    public TreeCeibaPentandra setLength(float length) {

        this.length = length;
        return this;
    }

    public TreeCeibaPentandra setBranch(int branch) {

        this.branch = branch;
        return this;
    }

    public TreeCeibaPentandra setVerStart(float verStart) {

        this.verStart = verStart;
        return this;
    }

    public TreeCeibaPentandra setVerRand(float verRand) {

        this.verRand = verRand;
        return this;
    }
}
