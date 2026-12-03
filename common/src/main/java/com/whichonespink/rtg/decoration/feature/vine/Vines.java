package com.whichonespink.rtg.decoration.feature.vine;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Plans hanging vine columns attached to neighbouring blocks.
 *
 * <p>Each candidate samples one height above the patch anchor rather than scanning every height.
 * Matching horizontal supports must expose a sturdy face. Those directions are added to the vine state,
 * which must survive at the initial attachment position.
 *
 * <p>The column extends downward for the sampled size, capped at 32 blocks, stopping at the anchor's
 * height, occupied space or a biome boundary. PlannedPatchPlacement checks the finished footprint.
 */
public final class Vines {

    public static final String ID = "rtg:vines";
    public static final String NAME = "Vines";

    public static List<String> materials() {

        return PatchMaterials.vanilla("vine");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Vines::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        var settings = brush.settings(PatchSettings.class).options().vine();
        var candidate = position.above(random.nextInt(settings.searchHeight() + 1));
        if (!PlacementSupport.air(world, candidate)) {
            return false;
        }

        boolean attached = false;
        for (var d : Direction.Plane.HORIZONTAL) {
            var q = candidate.relative(d);
            if (!DecorationWorldAccess.safe(world, q)) {
                continue;
            }

            var support = world.getBlockState(q);
            if (PlacementSupport.attachment(support, settings.attachment()) && support.isFaceSturdy(world, q,
                d.getOpposite())) {
                state = state.setValue(switch (d) {
                    case NORTH -> BlockStateProperties.NORTH;
                    case SOUTH -> BlockStateProperties.SOUTH;
                    case EAST -> BlockStateProperties.EAST;
                    default -> BlockStateProperties.WEST;
                }, true);
                attached = true;
            }
        }

        if (!attached || !state.canSurvive(world, candidate)) {
            return false;
        }

        for (int y = 0; y < Math.min(size, 32); y++) {
            var q = candidate.below(y);
            if (q.getY() < position.getY() || !PlacementSupport.air(world, q) || !BrushPlacementRules.sameBiome(world, q,
                biome)) {
                break;
            }

            plan.put(q, state);
        }

        return !plan.isEmpty();
    }
}
