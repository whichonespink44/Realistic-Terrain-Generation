package com.whichonespink.rtg.decoration.feature.tree.species.pinus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a ponderosa pine with a reinforced base, occasional lower branches and an irregular crown.
 * The ground check covers four positions beside the centre to support the added base columns.
 * Crown branches shorten near the top and carry compact foliage clusters.
 *
 * <p>Trunk and crown sizes control separate vertical sections. Geometry is buffered through
 * TreeGenerator's placement helpers, with final bounds and block-conflict checks performed by
 * the caller when it commits TreeCanvas.
 */
public class TreePinusPonderosa extends TreeGenerator {

    protected BlockState trunkLog;

    public TreePinusPonderosa() {

        super();
    }

    public float estimatedSize() {

        float branchLength = crownSize / 6 + 1;
        return branchLength * branchLength / 30f;
    }

    public int furthestLikelyExtension() {

        return 9;
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        this.trunkLog = this.getTrunkLog(this.logBlock);

        if (!this.isGroundValid(world, new ArrayList<BlockPos>(Arrays.asList(
            new BlockPos(x + 1, y, z),
            new BlockPos(x - 1, y, z),
            new BlockPos(x, y, z + 1),
            new BlockPos(x, y, z - 1)
        )))) {
            return false;
        }

        int i;
        for (i = 0; i < trunkSize; i++) {
            if (!this.placeTrunkBlock(world, new BlockPos(x, y, z), this.generateFlag)) {
                return false;
            }

            if (i > 5 && rand.nextInt(7) == 0) {
                int dX = -1 + rand.nextInt(3);
                int dZ = -1 + rand.nextInt(3);

                if (dX == 0 && dZ == 0) {
                    dX = -1 + rand.nextInt(3);
                    dZ = -1 + rand.nextInt(3);
                }

                buildBranch(world, rand, x, y, z, dX, dZ, 1, 1);
            }

            y++;
        }

        y = pos.getY();

        buildTrunk(world, rand, x + 1, y, z);
        buildTrunk(world, rand, x - 1, y, z);
        buildTrunk(world, rand, x, y, z + 1);
        buildTrunk(world, rand, x, y, z - 1);

        y += trunkSize;

        int pX = 0;
        int pZ = 0;
        int j;
        for (i = 0; i < crownSize; i++) {
            if (rand.nextInt(i < crownSize - 12 && i > 2 ? 3 : 2) <= 1 && i < crownSize - 2) {
                int dX = -1 + rand.nextInt(3);
                int dZ = -1 + rand.nextInt(3);

                if (dX == 0 && dZ == 0) {
                    dX = -1 + rand.nextInt(3);
                    dZ = -1 + rand.nextInt(3);
                }

                if (pX != 0 && pX == dX && rand.nextInt(3) < 2) {
                    dX = -dX;
                }

                if (pZ != 0 && pZ == dZ && rand.nextInt(3) < 2) {
                    dZ = -dZ;
                }

                pX = dX;
                pZ = dZ;

                int logSize;
                if (i < crownSize - 12 && i > 3) {
                    logSize = 3;
                }
                else if (i < crownSize - 8) {
                    logSize = 2;
                }
                else {
                    logSize = 1;
                }

                int leafSize = i < crownSize - 4 ? 2 : 1;

                buildBranch(world, rand, x, y, z, dX, dZ,
                    logSize,
                    leafSize
                );
            }

            this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);

            if (i < crownSize - 2) {
                if (rand.nextBoolean()) {
                    buildLeaves(world, x, y, z + 1);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x, y, z - 1);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x + 1, y, z);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x - 1, y, z);
                }
            }

            y++;
        }

        buildLeaves(world, x, y - 1, z + 1);
        buildLeaves(world, x, y - 1, z - 1);
        buildLeaves(world, x + 1, y - 1, z);
        buildLeaves(world, x - 1, y - 1, z);
        buildLeaves(world, x, y, z);

        return true;
    }

    @Override
    public void buildTrunk(TreeCanvas world, Random rand, int x, int y, int z) {

        int h = (int) Math.ceil(this.trunkSize / 4f);
        h = h + rand.nextInt(h * 2);
        for (int i = -1; i < h; i++) {
            this.placeLogBlock(world, new BlockPos(x, y + i, z), this.trunkLog, this.generateFlag);
        }
    }

    @Override
    public void buildBranch(TreeCanvas world, Random rand, int x, int y, int z, int dX, int dZ, int logLength, int leaveSize) {

        if (logLength == 3 && Math.abs(dX) + Math.abs(dZ) == 2) {

        }

        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                for (int k = 0; k < 1; k++) {
                    if (Math.abs(i) + Math.abs(j) + Math.abs(k) < leaveSize + 1) {
                        buildLeaves(world, x + i + (dX * logLength), y + k, z + j + (dZ * logLength));
                    }
                }
            }
        }

        buildLeaves(world, x + (dX * logLength), y + 1, z + (dZ * logLength));

        for (int m = 1; m <= logLength; m++) {
            if (m < logLength) {
                this.placeLogBlock(world, new BlockPos(x + (dX * m), y, z + (dZ * m)), this.logBlock, this.generateFlag);
            }
            else {

                this.placeLeavesBlock(world, new BlockPos(x + (dX * m), y, z + (dZ * m)), this.logBlock, this.generateFlag);
            }

            if (m > 1) {

                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        for (int k = 0; k < 1; k++) {
                            if (Math.abs(i) + Math.abs(j) + Math.abs(k) < leaveSize + 1) {
                                buildLeaves(world, x + i + (dX * m), y + k, z + j + (dZ * m));
                            }
                        }
                    }
                }

                buildLeaves(world, x + (dX * m), y + 1, z + (dZ * m));
            }
        }
    }

    @Override
    public void buildLeaves(TreeCanvas world, int x, int y, int z) {

        if (!this.noLeaves) {
            this.placeLeavesBlock(world, new BlockPos(x, y, z), this.leavesBlock, this.generateFlag);
        }
    }
}
