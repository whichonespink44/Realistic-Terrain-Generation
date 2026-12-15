package com.whichonespink.rtg.decoration.feature.bamboo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.ColumnPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;

public final class Bamboo {

    public static final String ID = "rtg:bamboo";
    public static final String NAME = "Bamboo";

    private record MaterialCatalogue(int count, List<String> ids) {

    }

    private static volatile MaterialCatalogue catalogue;

    public static List<String> materials() {

        int count = BuiltInRegistries.BLOCK.size();
        var cached = catalogue;
        if (cached != null && cached.count() == count) {
            return cached.ids();
        }

        var result = new ArrayList<String>();
        for (var block : BuiltInRegistries.BLOCK) {
            result.add(BuiltInRegistries.BLOCK.getKey(block).toString());
        }

        Collections.sort(result);
        var ids = List.copyOf(result);
        catalogue = new MaterialCatalogue(count, ids);
        return ids;
    }

    public static Brush create() {

        return PatchBrushes.create(ID, NAME, new PatchSettings(6, 24, 8, 16, 0, false,
            List.of(PatchMaterials.variant("bamboo", 100))), 5, .6);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Bamboo::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!(state.getBlock() instanceof BambooStalkBlock) || !state.canSurvive(world, position)
            || !ColumnPlacement.clear(world, position, state, size)) {
            return false;
        }

        int height = Math.min(size, 32);
        for (int y = 0; y < height; y++) {
            BambooLeaves leaves = BambooLeaves.NONE;
            if (y >= height - 2) {
                leaves = BambooLeaves.LARGE;
            }
            else if (y == height - 3) {
                leaves = BambooLeaves.SMALL;
            }

            var segment = state.setValue(BlockStateProperties.AGE_1, 1)
                .setValue(BlockStateProperties.BAMBOO_LEAVES, leaves)
                .setValue(BlockStateProperties.STAGE, y == height - 1 ? 1 : 0);
            plan.put(position.above(y), segment);
        }

        return true;
    }
}
