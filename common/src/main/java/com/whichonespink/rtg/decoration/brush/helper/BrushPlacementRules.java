package com.whichonespink.rtg.decoration.brush.helper;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Checks biome membership and bank restrictions for brush anchors and footprints.
 *
 * <p>With an active brush, placement applies its filters and requires bank targets to match a prepared
 * site's column, height, biome and substrate. Biome targets use the world's biome membership instead.
 *
 * <p>sameBiome is a looser footprint check. It requires safe world access but can use a bank site's biome
 * without requiring the site's height or substrate, allowing a canopy to overhang its accepted anchor.
 */
public final class BrushPlacementRules {

    public static long columnKey(BlockPos position) {

        return ((long) position.getX() << 32) ^ (position.getZ() & 0xffffffffL);
    }

    public static boolean substrate(WorldGenLevel world, BlockPos position, BrushTarget target) {

        var blockState = world.getBlockState(position.below());
        return switch (target) {
            case LUSH_BANKS -> blockState.is(Blocks.GRASS_BLOCK) || blockState.is(Blocks.MOSS_BLOCK)
                || blockState.is(Blocks.PALE_MOSS_BLOCK);
            case SANDY_BANKS -> blockState.is(BlockTags.SAND);
            default -> true;
        };
    }

    /**
     * Filters anchors, including each scattered plant. Canopies may overhang the bank.
     */
    public static boolean placement(WorldGenLevel world, BlockPos position, String biome) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame != null && frame.brush != null && !frame.brush.distribution().filters().allows(world, position)) {
            return false;
        }

        if (frame != null && frame.brush != null && frame.brush.target() != BrushTarget.BIOME) {
            var site = frame.banks.get(columnKey(position));
            return site != null && site.pos().getY() == position.getY() && site.biome().equals(biome)
                && substrate(world, position, frame.brush.target());
        }

        return sameBiome(world, position, biome);
    }

    // Footprints can extend above a bank. Only anchors need its height and substrate checks.
    public static boolean sameBiome(WorldGenLevel world, BlockPos position, String biome) {

        if (!DecorationWorldAccess.safe(world, position)) {
            return false;
        }

        if (world.getBiome(position).unwrapKey().map(k -> k.identifier().toString().equals(biome)).orElse(false)) {
            return true;
        }

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.brush == null || frame.brush.target() == BrushTarget.BIOME) {
            return false;
        }

        var site = frame.banks.get(columnKey(position));
        return site != null && site.biome().equals(biome);
    }

}
