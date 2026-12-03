package com.whichonespink.rtg.generation;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import com.whichonespink.rtg.generation.protection.StructureExposure;

/**
 * Checks structure height limits and open-water requirements using small fixtures.
 *
 * <p>Synthetic pieces distinguish absolute height from piece size. Noise columns exercise water
 * depth, overhead cover and caller-supplied vertical bounds. The checks evaluate exposure rules
 * without assembling or placing a real structure.</p>
 */
public final class StructureExposureTest {

    public static void run() {

        require(StructureExposure.belowHeightLimit(List.of(new Piece(0, 60))), "Y60 is allowed");
        require(!StructureExposure.belowHeightLimit(List.of(new Piece(0, 61))), "Y61 is rejected");
        require(!StructureExposure.belowHeightLimit(List.of(new Piece(0, 59), new Piece(60, 61))),
            "Highest absolute piece matters, not tallest piece span");
        require(StructureExposure.belowHeightLimit(List.of(new Piece(-50, -20), new Piece(59, 60))),
            "Multiple pieces below the ceiling are allowed");
        require(!StructureExposure.belowHeightLimit(List.of()), "Empty candidates are rejected");
        BlockState[] blocks = new BlockState[128];
        Arrays.fill(blocks, Blocks.AIR.defaultBlockState());
        for (int y = 50; y <= 62; y++) {
            blocks[y] = Blocks.WATER.defaultBlockState();
        }

        var column = new NoiseColumn(0, blocks);
        require(StructureExposure.openWaterColumn(column, 62, 10, 128), "Deep open water passes");
        require(!StructureExposure.openWaterColumn(column, 62, 14, 128), "Insufficient depth fails");
        blocks[62] = Blocks.STONE.defaultBlockState();
        require(!StructureExposure.openWaterColumn(column, 62, 10, 128), "Land at water level fails");
        blocks[62] = Blocks.LAVA.defaultBlockState();
        require(!StructureExposure.openWaterColumn(column, 62, 10, 128), "Lava is not water");
        blocks[62] = Blocks.WATER.defaultBlockState();
        blocks[90] = Blocks.STONE.defaultBlockState();
        require(!StructureExposure.openWaterColumn(column, 62, 10, 128), "Covered water fails");
        blocks[90] = Blocks.AIR.defaultBlockState();
        require(StructureExposure.openWaterColumn(column, 55, 3, 56), "Caller supplies sea level and world ceiling");
        System.out.println("STRUCTURE POLICY PASS: Y60 boundary, multi-piece ceiling, water depth and sky");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Piece extends StructurePiece {

        private Piece(int minY, int maxY) {

            super(StructurePieceType.JIGSAW, 0, new BoundingBox(0, minY, 0, 4, maxY, 4));
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {

        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                                RandomSource random, BoundingBox bounds, ChunkPos chunk, BlockPos reference) {

        }
    }
}
