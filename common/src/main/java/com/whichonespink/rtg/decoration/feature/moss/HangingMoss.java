package com.whichonespink.rtg.decoration.feature.moss;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.HangingMossBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Places hanging moss beneath canopy blocks without replacing existing vegetation.
 */
public final class HangingMoss {

    public static final String ID = "rtg:hanging_moss";
    public static final String NAME = "Hanging Moss";

    public static Brush create() {

        return PatchBrushes.create(ID, NAME,
            new PatchSettings(5, 20, 1, 4, 0, false,
                List.of(PatchMaterials.variant("pale_hanging_moss", 100))), 3, .4);
    }

    public static List<String> materials() {

        var result = new ArrayList<String>();
        for (var block : BuiltInRegistries.BLOCK) {
            result.add(BuiltInRegistries.BLOCK.getKey(block).toString());
        }

        Collections.sort(result);
        return result;
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, HangingMoss::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                BlockState moss, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!(moss.getBlock() instanceof HangingMossBlock)) {
            return false;
        }

        for (int height = 2; height <= 32; height++) {
            var support = origin.above(height);
            if (!DecorationWorldAccess.safe(world, support)) {
                return false;
            }

            var state = world.getBlockState(support);
            if (state.isAir()) {
                continue;
            }

            if (!state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
                return false;
            }

            var start = support.below();
            if (!world.getBlockState(start).isAir() || !moss.canSurvive(world, start)) {
                return false;
            }

            int length = Math.min(Math.clamp(size, 1, 16), height - 1);
            for (int step = 0; step < length; step++) {
                var position = start.below(step);
                if (!DecorationWorldAccess.safe(world, position) || !world.getBlockState(position).isAir()) {
                    break;
                }

                plan.put(position, moss.setValue(HangingMossBlock.TIP, false));
            }

            if (plan.isEmpty()) {
                return false;
            }

            plan.put(start.below(plan.size() - 1), moss.setValue(HangingMossBlock.TIP, true));
            return true;
        }

        return false;
    }

    private HangingMoss() {

    }
}
