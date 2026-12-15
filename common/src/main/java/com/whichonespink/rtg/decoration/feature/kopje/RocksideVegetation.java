package com.whichonespink.rtg.decoration.feature.kopje;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

public final class RocksideVegetation {

    public static Brush trees() {

        Brush b = TreePlacement.create();
        return new Brush(b.id(), "Rockside Trees", "rtg:rockside_trees", true, b.distribution(), b.settings());
    }

    public static Brush shrubs() {

        Brush b = Shrubs.create();
        return new Brush(b.id(), "Rockside Shrubs", "rtg:rockside_shrubs", true, b.distribution(), b.settings());
    }

    public static boolean trees(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        return nearRock(world, origin) && TreePlacement.place(world, origin, biome, brush, random);
    }

    public static boolean shrubs(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        return nearRock(world, origin) && Shrubs.place(world, origin, biome, brush, random);
    }

    public static boolean nearRock(WorldGenLevel world, BlockPos origin) {

        if (!DecorationWorldAccess.safe(world, origin)) {
            return false;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.getX(), origin.getZ());
        BlockPos base = null;
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 64); y--) {
            BlockPos p = new BlockPos(origin.getX(), y, origin.getZ());
            if (!DecorationWorldAccess.safe(world, p)) {
                return false;
            }

            var state = world.getBlockState(p);
            if (DecorationGround.soil(state)) {
                base = p.above();
                break;
            }

            if (!state.isAir() && !state.is(BlockTags.LEAVES) && !state.canBeReplaced()) {
                return false;
            }
        }

        if (base == null) {
            return false;
        }

        // Sample exposed rock above the planting level; ordinary buried stone does not qualify.
        for (int x = -8; x <= 8; x += 2) {
            for (int z = -8; z <= 8; z += 2) {
                if (x * x + z * z > 64) {
                    continue;
                }

                for (int y = 1; y <= 4; y++) {
                    BlockPos p = base.offset(x, y, z);
                    if (!DecorationWorldAccess.safe(world, p)) {
                        continue;
                    }

                    var state = world.getBlockState(p);
                    if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.COBBLESTONE)
                        || state.is(Blocks.MOSSY_COBBLESTONE)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private RocksideVegetation() {

    }
}
