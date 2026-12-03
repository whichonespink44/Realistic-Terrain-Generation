package com.whichonespink.rtg.decoration.feature.cobweb;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Plans individual cobweb blocks near enough matching neighbours.
 *
 * <p>Each candidate samples one vertical offset within the configured search height and must be air.
 * All six adjacent directions contribute to the attachment count when safely accessible and accepted
 * by PlacementSupport's attachment filter.
 *
 * <p>A candidate meeting the minimum count adds one block to the plan. Patch size doesn't enlarge
 * the web, and PlannedPatchPlacement performs the final footprint checks.
 */
public final class Cobwebs {

    public static final String ID = "rtg:cobwebs";
    public static final String NAME = "Cobwebs";

    public static List<String> materials() {

        return PatchMaterials.vanilla("cobweb");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Cobwebs::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        var settings = brush.settings(PatchSettings.class).options().cobweb();
        var candidate = position.above(random.nextInt(settings.searchHeight() + 1));
        if (!PlacementSupport.air(world, candidate)) {
            return false;
        }

        int neighbours = 0;
        for (var direction : Direction.values()) {
            var neighborPosition = candidate.relative(direction);
            if (DecorationWorldAccess.safe(world, neighborPosition)
                && PlacementSupport.attachment(world.getBlockState(neighborPosition), settings.attachment())) {
                neighbours++;
            }
        }

        if (neighbours < settings.minAttachment()) {
            return false;
        }

        plan.put(candidate, state);
        return true;
    }
}
