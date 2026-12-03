package com.whichonespink.rtg.decoration.feature.tree.helper;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bundles default log, bark-covered branch and leaf states for tree constructors.
 * Picker supplies the fixed oak, birch and spruce families used by those constructors. Leaves start
 * with distance one.
 *
 * <p>This doesn't discover registered material families or apply authored overrides. TreePalette handles
 * those choices when a tree is configured for placement.
 */
public final class TreeMaterials {

    public final BlockState log, branches, leaves;

    TreeMaterials(Block log, Block wood, Block leaves) {

        this.log = log.defaultBlockState();
        this.branches = wood.defaultBlockState();
        this.leaves = leaves.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
    }

    public static final class Picker {

        public final TreeMaterials oak = new TreeMaterials(Blocks.OAK_LOG, Blocks.OAK_WOOD, Blocks.OAK_LEAVES), birch = new TreeMaterials(Blocks.BIRCH_LOG, Blocks.BIRCH_WOOD, Blocks.BIRCH_LEAVES), spruce = new TreeMaterials(Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD, Blocks.SPRUCE_LEAVES);
    }
}
