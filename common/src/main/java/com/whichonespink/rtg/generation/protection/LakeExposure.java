package com.whichonespink.rtg.generation.protection;

import java.util.function.BiPredicate;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Checks whether a proposed lake's excavation footprint has solid cover above it.
 * Every column in the sixteen-block-square footprint must have a qualifying roof or the lake is exposed.
 *
 * <p>The roof search starts at the ocean-floor heightmap and stops above the highest possible excavation.
 * Logs, leaves and fluid-bearing blocks don't count as cover. This conservative footprint check doesn't
 * reconstruct the lake's randomly selected shape or consume feature randomness.
 */
public final class LakeExposure {

    /**
     * Conservative preflight of LakeFeature's entire 16x16x8 excavation envelope.
     * A roof must survive above its highest possible excavation (origin Y + 3).
     * The supplied predicate decides whether each column has a roof.
     */
    public static boolean exposedLake(BlockPos origin, BiPredicate<Integer, Integer> roof) {

        for (int x = origin.getX() - 8; x < origin.getX() + 8; x++) {
            for (int z = origin.getZ() - 8; z < origin.getZ() + 8; z++) {
                if (!roof.test(x, z)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean lakeRoof(WorldGenLevel level, BlockPos origin, int x, int z) {

        int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        var pos = new BlockPos.MutableBlockPos();
        for (int y = top; y >= origin.getY() + 4; y--) {
            var state = level.getBlockState(pos.set(x, y, z));

            // Trees, plants and water must not disguise an exposed surface lake as underground.
            if (state.getFluidState().isEmpty() && !state.is(BlockTags.LOGS)
                && !state.is(BlockTags.LEAVES) && state.isSolidRender()) {
                return true;
            }
        }

        return false;
    }

    private LakeExposure() {

    }
}
