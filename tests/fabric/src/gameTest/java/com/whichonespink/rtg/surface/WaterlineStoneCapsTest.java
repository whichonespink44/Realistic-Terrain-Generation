package com.whichonespink.rtg.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.surface.water.WaterlineStoneCaps;

/**
 * Checks removal of thin stone caps directly above water at sea level.
 *
 * <p>Compares every block in controlled chunk fixtures, including a negative chunk coordinate. Only the one- and
 * two-block caps should change, leaving thicker caps, other materials and non-water columns untouched.
 */
public final class WaterlineStoneCapsTest {

    @GameTest
    public void waterlineCaps(GameTestHelper test) throws Exception {

        for (var position : new ChunkPos[]{new ChunkPos(0, 0), new ChunkPos(-2, 3)}) {
            var chunk = new ProtoChunk(position, UpgradeData.EMPTY, test.getLevel(),
                PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
            int x = position.getMinBlockX();
            int z = position.getMinBlockZ();
            for (int column = 0; column < 8; column++) {
                chunk.setBlockState(new BlockPos(x + column, 62, z), Blocks.WATER.defaultBlockState());
                chunk.setBlockState(new BlockPos(x + column, 63, z), Blocks.STONE.defaultBlockState());
            }

            chunk.setBlockState(new BlockPos(x + 1, 64, z), Blocks.STONE.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 2, 64, z), Blocks.STONE.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 2, 65, z), Blocks.STONE.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 3, 63, z), Blocks.DIRT.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 4, 62, z), Blocks.LAVA.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 5, 62, z), Blocks.AIR.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 6, 64, z), Blocks.DIRT.defaultBlockState());
            chunk.setBlockState(new BlockPos(x + 7, 63, z), Blocks.AIR.defaultBlockState());
            BlockState[][][] before = new BlockState[16][16][8];
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    for (int dy = 0; dy < 8; dy++) {
                        before[dx][dz][dy] = chunk.getBlockState(new BlockPos(x + dx, 60 + dy, z + dz));
                    }
                }
            }

            remove(chunk, 63);
            for (int dx = 0; dx < 16; dx++) {
                for (int dz = 0; dz < 16; dz++) {
                    for (int dy = 0; dy < 8; dy++) {
                        BlockState expected = before[dx][dz][dy];
                        if (dz == 0 && ((dx == 0 && dy == 3) || (dx == 1 && (dy == 3 || dy == 4)))) {
                            expected = Blocks.AIR.defaultBlockState();
                        }

                        if (!expected.equals(chunk.getBlockState(new BlockPos(x + dx, 60 + dy, z + dz)))) {
                            throw new AssertionError("Only one- and two-block stone caps directly above water are removed");
                        }
                    }
                }
            }
        }

        test.succeed();
    }

    private static void remove(ChunkAccess chunk, int sea) {

        WaterlineStoneCaps.remove(chunk, sea);
    }
}
