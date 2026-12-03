package com.whichonespink.rtg.generation.protection;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/**
 * Checks assembled structure pieces against a land height limit or sampled open-water conditions.
 * Each instance retains sampled base columns for one structure generation context.
 *
 * <p>The land test requires every piece's upper bound to be at or below Y60. It doesn't prove enclosure.
 * The water test samples each piece's corners and centre, requiring water depth based on its height and
 * air above the waterline. This is an approximation rather than proof across the entire footprint.
 * Base-column queries don't request generated chunks or consume the structure's random sequence.
 */
public final class StructureExposure {

    private static final int MAX_STRUCTURE_Y = 60;
    private final Structure.GenerationContext context;
    private final Map<Long, NoiseColumn> waterColumns = new HashMap<>();

    public StructureExposure(Structure.GenerationContext context) {

        this.context = context;
    }

    public static boolean belowHeightLimit(List<StructurePiece> pieces) {

        if (pieces.isEmpty()) {
            return false;
        }

        for (var piece : pieces) {
            if (!belowHeightLimit(piece.getBoundingBox())) {
                return false;
            }
        }

        return true;
    }

    static boolean belowHeightLimit(BoundingBox box) {

        // Y60 is inclusive. This deliberately does not prove enclosure or include scatter margins.
        return box.maxY() <= MAX_STRUCTURE_Y;
    }

    public boolean openWater(List<StructurePiece> pieces) {

        if (pieces.isEmpty() || pieces.size() > 256) {
            return false;
        }

        int waterY = context.chunkGenerator().getSeaLevel() - 1;
        for (var piece : pieces) {
            var box = piece.getBoundingBox();
            if (box.getXSpan() <= 0 || box.getZSpan() <= 0 || box.getYSpan() <= 0
                || box.getYSpan() > context.heightAccessor().getHeight()) {
                return false;
            }

            // Corners and centre are an intentional approximation, not proof of the entire footprint.
            if (!waterAt(box.minX(), box.minZ(), box, waterY)
                || !waterAt(box.minX(), box.maxZ(), box, waterY)
                || !waterAt(box.maxX(), box.minZ(), box, waterY)
                || !waterAt(box.maxX(), box.maxZ(), box, waterY)
                || !waterAt(box.getCenter().getX(), box.getCenter().getZ(), box, waterY)) {
                return false;
            }
        }

        return true;
    }

    private boolean waterAt(int x, int z, BoundingBox box, int waterY) {

        long key = BlockPos.asLong(x, 0, z);
        var column = waterColumns.get(key);
        if (column == null) {
            column = context.chunkGenerator().getBaseColumn(x, z,
                context.heightAccessor(), context.randomState());
            waterColumns.put(key, column);
        }

        return openWaterColumn(column, waterY, Math.max(2, box.getYSpan()), context.heightAccessor().getMaxY());
    }

    public static boolean openWaterColumn(NoiseColumn column, int waterY, int depth, int maxY) {

        for (int y = waterY - depth + 1; y <= waterY; y++) {
            if (!column.getBlock(y).getFluidState().is(FluidTags.WATER)) {
                return false;
            }
        }

        for (int y = waterY + 1; y < maxY; y++) {
            if (!column.getBlock(y).isAir()) {
                return false;
            }
        }

        return true;
    }
}
