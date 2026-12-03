package com.whichonespink.rtg.decoration.custom;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;

import com.whichonespink.rtg.decoration.brush.Brush;

/**
 * Runs a custom brush callback and commits its accepted writes.
 *
 * <p>Each attempt gets a fresh CustomDecorationContext using the caller's random source. A false result
 * skips commit, and closing the context clears queued writes even when the callback fails.
 *
 * <p>Runtime failures are rethrown with the decoration type, brush, biome and position. Commit failures
 * can leave partial world writes, unlike failures before commit begins.
 */
public final class CustomDecorationExecutor {

    public static boolean place(WorldGenLevel level, BlockPos pos, String biome, Brush brush,
                                Random random) {

        try (var context = new CustomDecorationContext(level, pos, biome, random)) {
            if (!brush.custom().place(context)) {
                return false;
            }

            return context.commit();
        }
        catch (RuntimeException exception) {
            throw new IllegalStateException("Custom decoration " + brush.type() + " brush " + brush.id()
                + " in " + biome + " at " + pos, exception);
        }
    }

}
