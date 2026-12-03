package com.whichonespink.rtg.decoration.feature.fireflybush;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlantPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;

/**
 * Places firefly bushes either on the surface or hidden beneath an intact cover block.
 *
 * <p>Surface placement uses the ordinary patch and plant helpers. A positive burial setting instead
 * places the bush two blocks below the surface-air anchor, leaving the existing surface block as a lid.
 *
 * <p>Hidden placement requires replaceable soil at the target, a solid non-falling cover without a
 * block entity or fluid, solid dry sides and a surviving bush state. It doesn't excavate an open pocket.
 */
public final class FireflyBushes {

    public static final String ID = "rtg:firefly_bush";
    public static final String NAME = "Firefly Bush";

    public static List<String> materials() {

        return PatchMaterials.vanilla("firefly_bush");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 8, 1, 1, 0, false, palette);
        return PatchBrushes.create(ID, NAME, settings, .5, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground,
            FireflyBushes::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        if (brush.settings(PatchSettings.class).fireflyBush().burial() > 0) {
            return buriedFirefly(world, position, biome, state);
        }

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }

    // Keep the existing surface as the lid.
    private static boolean buriedFirefly(WorldGenLevel world, BlockPos surfaceAir, String biome, BlockState bush) {

        var position = surfaceAir.below(2);
        var cover = position.above();
        var cap = world.getBlockState(cover);
        var old = world.getBlockState(position);
        if (!PlacementSupport.same(world, position, biome) || !DecorationGround.soil(old) || old.hasBlockEntity()
            || !old.getFluidState().isEmpty()
            || !cap.isSolidRender() || cap.getBlock() instanceof FallingBlock || cap.hasBlockEntity()
            || !cap.getFluidState().isEmpty()
            || !bush.canSurvive(world, position)) {
            return false;
        }

        // Do not expose the hidden bush through a hillside or an adjacent water cell.
        for (var direction : Direction.Plane.HORIZONTAL) {
            var side = world.getBlockState(position.relative(direction));
            if (!side.isSolidRender() || !side.getFluidState().isEmpty()) {
                return false;
            }
        }

        return world.setBlock(position, bush, 2);
    }
}
