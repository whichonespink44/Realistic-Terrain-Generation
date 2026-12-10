package com.whichonespink.rtg.decoration.feature.mushroom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Plans complete mushrooms before writing, preserving occupied canopy and ground cover.
 */
public final class GiantMushrooms {

    public static final String ID = "rtg:giant_mushrooms";
    public static final String NAME = "Giant Mushrooms";

    public static Brush create() {

        var settings = new PatchSettings(2, 1, 4, 7, 0, false,
            List.of(PatchMaterials.variant("brown_mushroom_block", 60),
                PatchMaterials.variant("red_mushroom_block", 40)));
        return PatchBrushes.create(ID, NAME, settings, .5, .4);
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

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, GiantMushrooms::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                BlockState cap, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!DecorationWorldAccess.safe(world, origin.below())) {
            return false;
        }

        var ground = world.getBlockState(origin.below());
        if (!DecorationGround.soil(ground) && !ground.is(Blocks.MOSS_BLOCK)
            && !ground.is(Blocks.PALE_MOSS_BLOCK)) {
            return false;
        }

        if (cap.isAir() || cap.hasBlockEntity() || !cap.getFluidState().isEmpty()
            || !cap.isCollisionShapeFullBlock(world, origin)) {
            return false;
        }

        plan.putAll(shape(origin, cap, Blocks.MUSHROOM_STEM.defaultBlockState(), size,
            cap.is(Blocks.RED_MUSHROOM_BLOCK), true));
        for (var position : plan.keySet()) {
            if (!DecorationWorldAccess.safe(world, position) || !world.getBlockState(position).isAir()) {
                return false;
            }
        }

        return true;
    }

    public static Map<BlockPos, BlockState> shape(BlockPos origin, BlockState cap, BlockState stem,
                                                  int size, boolean domed, boolean caps) {

        var plan = new LinkedHashMap<BlockPos, BlockState>();
        int height = Math.clamp(size, 3, 16);

        int firstCap = domed ? height - 2 : height;
        for (int y = firstCap; caps && y <= height; y++) {
            int radius = domed ? 2 : 3;
            if (domed && y == height) {
                radius = 1;
            }

            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.abs(x) == radius && Math.abs(z) == radius && radius > 1) {
                        continue;
                    }

                    if (domed && y < height && Math.abs(x) < radius && Math.abs(z) < radius) {
                        continue;
                    }

                    plan.put(origin.offset(x, y, z), cap);
                }
            }
        }

        for (int y = 0; y < height; y++) {
            plan.put(origin.above(y), stem);
        }

        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            var state = entry.getValue();
            if (state.getBlock() instanceof HugeMushroomBlock) {
                for (Direction direction : Direction.values()) {
                    var property = switch (direction) {
                        case DOWN -> BlockStateProperties.DOWN;
                        case UP -> BlockStateProperties.UP;
                        case NORTH -> BlockStateProperties.NORTH;
                        case SOUTH -> BlockStateProperties.SOUTH;
                        case WEST -> BlockStateProperties.WEST;
                        case EAST -> BlockStateProperties.EAST;
                    };
                    state = state.setValue(property, !plan.containsKey(pos.relative(direction)));
                }

                entry.setValue(state);
            }
        }

        return plan;
    }

    private GiantMushrooms() {

    }
}
