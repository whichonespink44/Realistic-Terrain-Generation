package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Places ordinary boulders using the original RTG blob geometry.
 *
 * <p>Patch settings control sampling, material selection and optional water proximity. Candidates must
 * pass the brush placement rules, the height range and a one-in-chance draw before the downward support
 * search and shape generation.
 *
 * <p>BoulderShape supplies ordered offsets independently of the saved width and height fields.
 * The full access footprint is checked before writing, but occupied positions are skipped individually.
 * Replaceable blocks, snow and water can be replaced, with double-plant remnants above cleared.
 */
public final class Boulders {

    public static final String ID = "rtg:boulders";
    public static final String NAME = "Boulders";

    public static List<String> materials() {

        return PatchMaterials.vanilla("stone cobblestone mossy_cobblestone andesite tuff granite diorite");
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("cobblestone", 100));
        var settings = new PatchSettings(0, 1, 1, 2, 0, false, palette, 2, 2, 3, 5, 10);
        return PatchBrushes.create(ID, NAME, settings, 2, 0);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        if (!DecorationWorldAccess.safe(world, origin)) {
            return false;
        }

        var settings = brush.settings(PatchSettings.class);
        boolean changed = false;
        var allowed = materials();
        for (int i = 0; i < settings.samples(); i++) {
            int x = origin.getX() + random.nextInt(settings.spread() * 2 + 1) - settings.spread();
            int z = origin.getZ() + random.nextInt(settings.spread() * 2 + 1) - settings.spread();
            var position = new BlockPos(x, world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
            if (position.getY() < 60 || position.getY() > 255 || !BrushPlacementRules.placement(world, position, biome)
                || random.nextInt(settings.boulder().chance()) != 0) {
                continue;
            }

            String material = PatchPlacement.choose(settings, random);
            if (material == null || !allowed.contains(material)) {
                continue;
            }

            if (settings.waterEdge() && !PatchPlacement.water(world, position)) {
                continue;
            }

            changed |= placeShape(world, position,
                BuiltInRegistries.BLOCK.getValue(Identifier.parse(material)).defaultBlockState(), random);
        }

        return changed;
    }


    private static boolean placeShape(WorldGenLevel world, BlockPos position, BlockState state, Random random) {

        // Legacy search starts one block below the heightmap position and keeps the centre above support.
        while (position.getY() > 4) {
            var below = position.below();
            if (!DecorationWorldAccess.safe(world, below)) {
                return false;
            }

            var soil = world.getBlockState(below);
            if (soil.is(Blocks.SNOW_BLOCK) || soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT)
                || soil.is(Blocks.COARSE_DIRT) || soil.is(Blocks.PODZOL) || soil.is(Blocks.STONE)
                || soil.is(Blocks.GRAVEL) || soil.is(Blocks.CLAY) || soil.is(Blocks.SAND)) {
                break;
            }

            position = below;
        }

        if (position.getY() <= 4) {
            return false;
        }

        var shape = BoulderShape.create(random);

        // Retain the modern generation boundary guard, without rejecting ordinary obstructions.
        for (var local : shape) {
            if (!DecorationWorldAccess.safe(world, position.offset(local).above()) || !DecorationWorldAccess.safe(world,
                position.offset(local))) {
                return false;
            }
        }

        boolean changed = false;
        for (var local : shape) {
            var neighborPosition = position.offset(local);
            var old = world.getBlockState(neighborPosition);
            if (old.canBeReplaced() || old.is(Blocks.SNOW) || old.is(Blocks.WATER)) {
                world.setBlock(neighborPosition, state, 2);
                changed = true;
                if (world.getBlockState(neighborPosition.above()).getBlock() instanceof DoublePlantBlock) {
                    world.setBlock(neighborPosition.above(), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }

        return changed;
    }
}
