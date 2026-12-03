package com.whichonespink.rtg.decoration.feature.tree.species.ceiba;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a pochote with spreading roots, paired offset trunk columns and clustered upper foliage.
 * Several rising limbs end in multiple leaf clusters with wood inside them. Trunk size controls the
 * root junction, and crown size sets the height from which the upper limbs grow.
 *
 * <p>Branch length, count and slope are separate generator inputs. TreeType supplies the selected
 * dimensions and palette, while TreeCanvas buffers the blocks for final placement checks.
 */
public class TreeCeibaRosea extends TreeGenerator {

    protected float length;
    protected int branch;
    protected float verStart;
    protected float verRand;
    protected BlockState trunkLog;

    public TreeCeibaRosea() {

        super();

        length = 16f;
        branch = 5;
        verStart = 0.32f;
        verRand = 0.1f;
    }

    public TreeCeibaRosea(float length, int branch, float verStart, float verRand) {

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

        float r = rand.nextFloat() * 360;
        if (this.trunkSize > 0) {
            for (int k = 0; k < 5; k++) {
                generateBranch(world, rand, (double) x + 0.5, y + this.trunkSize, (double) z + 0.5, (120 * k) - 25 + rand.nextInt(50) + r, 1.6f + rand.nextFloat() * 0.1f, this.trunkSize * 1.6f, 1f, true);
            }
        }

        for (int i = y + this.trunkSize - 2; i < y + this.crownSize + 2; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, i, z), this.generateFlag);
            this.placeTrunkBlock(world, new BlockPos(x + 1, i, z + 1), this.generateFlag);
        }

        float horDir, verDir;
        int eX, eY, eZ;
        for (int j = 0; j < branch; j++) {
            horDir = (80 * j) - 40 + rand.nextInt(80);
            verDir = verStart + rand.nextFloat() * verRand;
            generateBranch(world, rand, (double) x + 0.5, y + this.crownSize, (double) z + 0.5, horDir, verDir, length, 1f, false);

            eX = (int) (Math.cos(horDir * Math.PI / 180D) * verDir * length);
            eZ = (int) (Math.sin(horDir * Math.PI / 180D) * verDir * length);
            eY = (int) ((1f - verDir) * length);

            for (int m = 0; m < 2; m++) {
                generateLeaves(world, rand, x + eX - 2 + rand.nextInt(5), y + this.crownSize + eY + rand.nextInt(2), z + eZ - 2 + rand.nextInt(5), 4f, 0.8f);
            }

            eX *= 0.8f;
            eY *= 0.8f;
            eZ *= 0.8f;

            generateLeaves(world, rand, x + eX, y + this.crownSize + eY, z + eZ, 3f, 0.8f);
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

    public void generateLeaves(TreeCanvas world, Random rand, double x, double y, double z, float size, float width) {

        float dist;
        int i, j, k, s = (int) (size - 1f), w = (int) ((size - 1f) * width);
        for (i = -w; i <= w; i++) {
            for (j = -s + 1; j <= s; j++) {
                for (k = -w; k <= w; k++) {
                    dist = Math.abs((float) i / width) + (float) Math.abs(j) + Math.abs((float) k / width);
                    if (dist <= size - 0.5f || (dist <= size && rand.nextBoolean())) {
                        if (dist < 1.3f) {
                            this.placeLogBlock(world, new BlockPos((int) x + i, (int) y + j, (int) z + k), this.logBlock, this.generateFlag);
                        }

                        if (!this.noLeaves) {

                            this.placeLeavesBlock(world, new BlockPos((int) x + i, (int) y + j, (int) z + k), this.leavesBlock, this.generateFlag);
                        }
                    }
                }
            }
        }
    }

    public TreeCeibaRosea setLength(float length) {

        this.length = length;
        return this;
    }

    public TreeCeibaRosea setBranch(int branch) {

        this.branch = branch;
        return this;
    }

    public TreeCeibaRosea setVerStart(float verStart) {

        this.verStart = verStart;
        return this;
    }

    public TreeCeibaRosea setVerRand(float verRand) {

        this.verRand = verRand;
        return this;
    }
}
