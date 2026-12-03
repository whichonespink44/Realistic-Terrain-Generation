package com.whichonespink.rtg.decoration.feature.cactus;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.ColumnPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Plans cactus columns with optional conversion of ordinary soil to sand.
 *
 * <p>PlannedPatchPlacement supplies the candidate, material and size. ColumnPlacement checks air and
 * cactus side clearance before this planner accepts existing sand or queues the configured sand
 * replacement over solid support.
 *
 * <p>The column and any soil replacement enter the same plan. Shared footprint checks run before
 * those writes are applied.
 */
public final class Cacti {

    public static final String ID = "rtg:cactus";
    public static final String NAME = "Cactus";

    public static List<String> materials() {

        return PatchMaterials.vanilla("cactus");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 3, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Cacti::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!ColumnPlacement.clear(world, position, state, size)) {
            return false;
        }

        var settings = brush.settings(PatchSettings.class).options().cactus();
        if (!world.getBlockState(position.below()).is(BlockTags.SAND)) {
            if (!settings.convertSoil() || !DecorationGround.soil(world.getBlockState(position.below()))
                || !DecorationWorldAccess.safe(world, position.below(2))
                || !world.getBlockState(position.below(2)).isSolidRender()) {
                return false;
            }

            plan.put(position.below(),
                BuiltInRegistries.BLOCK.getValue(Identifier.parse(settings.soil())).defaultBlockState());
        }

        ColumnPlacement.fill(position, state, size, plan);
        return true;
    }
}
