package com.whichonespink.rtg;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPendula;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusMonticola;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusNigra;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusPonderosa;
import com.whichonespink.rtg.decoration.feature.tree.species.quercus.TreeQuercusFalcata;

public final class TreeRootBarkTest {

    @GameTest
    public void rootFlares(GameTestHelper test) {

        List<TreeGenerator> trees = List.of(new TreeBetulaPendula(), new TreePinusMonticola(),
            new TreePinusNigra(), new TreePinusPonderosa(), new TreeQuercusFalcata());
        int covered = 0;
        int missedWithoutMarkers = 0;
        for (TreeGenerator tree : trees) {
            tree.setLogBlock(Blocks.SPRUCE_LOG.defaultBlockState());
            tree.setBranchBlock(Blocks.SPRUCE_LOG.defaultBlockState());
            tree.setTrunkSize(16).setCrownSize(8).setNoLeaves(true);
            tree.generate(TreeCanvas.plan(BlockPos.ZERO, 48), new Random(12), BlockPos.ZERO);
            for (int seed = 0; seed < 16; seed++) {
                TreeCanvas canvas = TreeCanvas.plan(BlockPos.ZERO, 24);
                for (int x = 3; x <= 5; x++) {
                    for (int z = -1; z <= 1; z++) {
                        canvas.put(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    }
                }

                tree.buildTrunk(canvas, new Random(seed), 4, 1, 0);
                BlockPos branchEnd = new BlockPos(10, 8, 0);
                canvas.put(branchEnd, Blocks.SPRUCE_LOG.defaultBlockState());
                var before = canvas.plannedBlocks();
                TreeCanvas unmarked = TreeCanvas.plan(BlockPos.ZERO, 24);
                for (var entry : before.entrySet()) {
                    unmarked.put(entry.getKey(), entry.getValue());
                }

                unmarked.coverExposedBaseEnds(Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD, 4);
                canvas.coverExposedBaseEnds(Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD, 4);
                var after = canvas.plannedBlocks();
                test.assertTrue(before.keySet().equals(after.keySet()), "Bark coverage changed geometry");
                test.assertTrue(after.get(branchEnd).is(Blocks.SPRUCE_LOG), "Detached branch end was covered");
                for (var entry : before.entrySet()) {
                    BlockPos position = entry.getKey();
                    if (!position.equals(branchEnd) && entry.getValue().is(Blocks.SPRUCE_LOG)) {
                        boolean exposed = canvas.getBlockState(position.above()).isAir()
                            || canvas.getBlockState(position.below()).isAir();
                        if (exposed) {
                            test.assertTrue(after.get(position).is(Blocks.SPRUCE_WOOD),
                                "Exposed root end remained a log: " + tree.getClass().getSimpleName());
                            covered++;
                            if (unmarked.getBlockState(position).is(Blocks.SPRUCE_LOG)) {
                                missedWithoutMarkers++;
                            }
                        }
                    }
                }
            }
        }

        test.assertTrue(covered > 50, "Root fixtures did not exercise enough exposed ends");
        test.assertTrue(missedWithoutMarkers > 0, "Fixtures did not reproduce the missing root markers");
        TreeCanvas stripped = TreeCanvas.plan(BlockPos.ZERO, 8);
        BlockPos root = new BlockPos(4, 2, 0);
        stripped.putRoot(root, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
        stripped.coverExposedBaseEnds(Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_WOOD, 1);
        test.assertTrue(stripped.getBlockState(root).is(Blocks.STRIPPED_SPRUCE_WOOD),
            "Stripped root did not retain its matching bark material");
        TreeCanvas custom = TreeCanvas.plan(BlockPos.ZERO, 8);
        custom.putRoot(root, Blocks.DIAMOND_BLOCK.defaultBlockState());
        custom.coverExposedBaseEnds(Blocks.DIAMOND_BLOCK, Blocks.DIAMOND_BLOCK, 1);
        test.assertTrue(custom.getBlockState(root).is(Blocks.DIAMOND_BLOCK), "Custom root material changed");
        test.succeed();
    }
}
