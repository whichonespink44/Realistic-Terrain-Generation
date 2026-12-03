package com.whichonespink.rtg.decoration.feature.tree.species.cocos;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a coconut palm with a curved stem and a fixed arrangement of drooping fronds.
 * The stem starts leaning in a cardinal direction and becomes more upright as it grows. The sum of
 * trunk and crown sizes controls the number of growth steps, not an exact vertical height.
 *
 * <p>Extra crown wood and leaf connections support the frond tips using normal leaf distances.
 * Occasional cocoa is added only where TreeCanvas finds supporting jungle logs. Materials and
 * dimensions come from TreeType, and the caller validates and commits the buffer.
 */
public class TreeCocosNucifera extends TreeGenerator {

    private static int leavesLength = 133;
    private static int[] leaves = new int[]{
        1, 0, 0,
        2, 0, 0,
        3, -1, 0,
        3, -2, 0,
        -1, 0, 0,
        -2, 0, 0,
        -3, -1, 0,
        -3, -2, 0,
        0, 0, 1,
        0, 0, 2,
        0, -1, 3,
        0, -2, 3,
        0, 0, -1,
        0, 0, -2,
        0, -1, -3,
        0, -2, -3,
        0, 1, 0,
        1, 1, 1,
        -1, 1, -1,
        -1, 1, 1,
        1, 1, -1,
        1, 2, 0,
        -1, 2, 0,
        0, 2, 1,
        0, 2, -1,
        2, 3, 0,
        3, 3, 0,
        4, 2, 0,
        -2, 3, 0,
        -3, 3, 0,
        -4, 2, 0,
        0, 3, 2,
        0, 3, 3,
        0, 2, 4,
        0, 3, -2,
        0, 3, -3,
        0, 2, -4,
        2, 2, -2,
        -2, 2, 2,
        -2, 2, -2,
        2, 2, 2,
        3, 2, -3,
        -3, 2, 3,
        -3, 2, -3,
        3, 2, 3
    };
    private static int cocoasLength = 16;
    private static int[] cocoas = new int[]{
        2, 0, -2, 1,
        1, 1, -2, 0,
        0, 0, -2, -1,
        3, -1, -2, 0
    };
    protected BlockState trunkLog;

    public TreeCocosNucifera() {

        super();

        this.setLogBlock(Blocks.JUNGLE_LOG.defaultBlockState());
        this.setLeavesBlock(Blocks.JUNGLE_LEAVES.defaultBlockState());
        this.trunkSize = 8;
        this.crownSize = 7;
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

        double horDir = getRandomDir(rand);
        float verDir = 0.3f + rand.nextFloat() * 0.4f;
        float length = (float) (this.trunkSize + this.crownSize);
        double posX = x;
        double posY = y;
        double posZ = z;
        float c = 0f;
        float loss = 0f;

        if (verDir < 0f) {
            verDir = -verDir;
        }

        float velY = 1f - verDir;

        if (verDir > 1f) {
            verDir = 1f - (verDir - 1f);
        }

        float velX = (float) Math.cos(horDir * Math.PI / 180D) * verDir;
        float velZ = (float) Math.sin(horDir * Math.PI / 180D) * verDir;

        while (c < length) {

            if (c < trunkSize) {
                world.putRoot(new BlockPos((int) posX, (int) posY, (int) posZ), this.trunkLog);
            }
            else {
                this.placeLogBlock(world, new BlockPos((int) posX, (int) posY, (int) posZ), this.trunkLog, this.generateFlag);
            }

            if (c < length - 3) {
                loss = Math.abs(velX) + Math.abs(velZ);
                posX += velX *= 0.9f;
                posZ += velZ *= 0.9f;
                loss = loss - (Math.abs(velX) + Math.abs(velZ));
                posY += velY += loss;
            }
            else {
                posY += velY;
            }

            c += 1f;
        }

        x = (int) posX;
        y = (int) posY - 1;
        z = (int) posZ;

        if (!this.noLeaves) {

            for (int j = 0; j < leavesLength; j += 3) {
                this.placeLeavesBlock(world, new BlockPos(x + leaves[j], y + leaves[j + 1], z + leaves[j + 2]), this.leavesBlock, this.generateFlag);
            }
        }

        if (!this.noLeaves) {

            // Keep the original frond tips, but support them with face-connected paths of at most six leaves.
            // The diagonal tips are eight steps from the old crown centre, so leaf bridges alone cannot work.
            for (int dy = 0; dy <= 2; dy++) {
                this.placeLogBlock(world, new BlockPos(x, y + dy, z), this.logBlock, this.generateFlag);
            }

            for (int sign : new int[]{-1, 1}) {
                for (int axis : new int[]{0, 2}) {
                    for (int[] point : new int[][]{{3, 0}, {2, 2}, {3, 2}}) {
                        int dx = axis == 0 ? sign * point[0] : 0, dz = axis == 2 ? sign * point[0] : 0;
                        this.placeLeavesBlock(world, new BlockPos(x + dx, y + point[1], z + dz), this.leavesBlock, this.generateFlag);
                    }
                }
            }

            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    for (int[] point : new int[][]{{1, 2, 1}, {2, 2, 1}, {3, 2, 2}}) {
                        this.placeLeavesBlock(world, new BlockPos(x + sx * point[0], y + point[1], z + sz * point[2]), this.leavesBlock, this.generateFlag);
                    }
                }
            }
        }

        for (int k = 0; k < cocoasLength; k += 4) {
            if (rand.nextInt(20) == 0) {
                world.placeSupportedCocoa(new BlockPos(x + cocoas[k + 1], y + cocoas[k + 2], z + cocoas[k + 3]));
            }
        }

        return true;
    }

    public double getRandomDir(Random rand) {

        switch (rand.nextInt(4)) {
            case 0:
                return -180D;
            case 1:
                return -90D;
            case 2:
                return 0D;
            case 3:
                return 90D;
        }

        return 0D;
    }
}
