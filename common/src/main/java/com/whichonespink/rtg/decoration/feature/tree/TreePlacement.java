package com.whichonespink.rtg.decoration.feature.tree;

import java.util.Random;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Adapts an authored tree brush into one weighted tree-generation attempt.
 * It selects a variant, checks that its palette is available for that tree, and searches down from
 * the surface for ground accepted by the selected TreeType.
 *
 * <p>Brush placement rules and a local spacing scan run before height is chosen. The spacing scan
 * rejects nearby logs and ice-tree materials. TreeType then handles species-specific configuration,
 * geometry and placement, including the separate vanilla mega-jungle path.
 *
 * <p>BrushExecutor routes eligible single-variant Socotra brushes through DracaenaCinnabariPlacement
 * instead, allowing those large trees to span chunks.
 */
public final class TreePlacement {

    public static Brush create() {

        return new Brush(UUID.randomUUID().toString(), "Trees", "rtg:trees", true, new BrushDistribution(8, 80, .5),
            RecipeBook.GSON.toJsonTree(TreeBrushSettings.defaults()).getAsJsonObject());
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        var settings = brush.settings(TreeBrushSettings.class);
        int total = settings.variants().stream().mapToInt(TreeBrushSettings.Variant::weight).sum();
        if (total == 0 || !TreeWorldAccess.safe(world, origin)) {
            return false;
        }

        int choice = random.nextInt(total);
        TreeBrushSettings.Variant variant = null;
        for (var v : settings.variants()) {
            choice -= v.weight();
            if (choice < 0) {
                variant = v;
                break;
            }
        }

        // An unavailable material from an uninstalled mod is an unsuccessful attempt, not a chunk crash.
        String material = variant.palette();
        if (TreePalette.forTree(variant.generator()).stream().noneMatch(palette -> palette.id().equals(material))) {
            return false;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.getX(), origin.getZ());
        BlockPos base = null;
        for (int y = top - 1; y >= Math.max(world.getMinY() + 1, top - 96); y--) {
            var pos = new BlockPos(origin.getX(), y, origin.getZ());
            if (!TreeWorldAccess.safe(world, pos)) {
                return false;
            }

            var state = world.getBlockState(pos);
            if (variant.generator().acceptsGround(state)) {
                base = pos.above();
                break;
            }

            if (!TreeWorldAccess.replaceable(state)) {
                return false;
            }
        }

        if (base == null || !BrushPlacementRules.placement(world, base, biome)) {
            return false;
        }

        int distance = settings.spacing();
        for (int x = -distance; x <= distance; x++) {
            for (int z = -distance; z <= distance; z++) {
                if (x * x + z * z >= distance * distance) {
                    continue;
                }

                for (int y = -2; y <= 3; y++) {
                    var pos = base.offset(x, y, z);
                    if (!TreeWorldAccess.safe(world, pos)) {
                        return false;
                    }

                    var state = world.getBlockState(pos);
                    boolean ice = state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
                    boolean selectedFloor = y < 0 && ice && TreeWorldAccess.selectedTreeGround(state);
                    if (state.is(BlockTags.LOGS) || ice && !selectedFloor) {
                        return false;
                    }
                }
            }
        }

        int height = variant.minHeight() + random.nextInt(variant.maxHeight() - variant.minHeight() + 1);
        return variant.generator().generateBrush(world, base, variant, height, random).success();
    }
}
