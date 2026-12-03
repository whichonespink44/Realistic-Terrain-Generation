package com.whichonespink.rtg.surface.condition;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Evaluates a vertical surface gradient using the first float from vanilla's positional xoroshiro generator.
 * The preparation mixin selects it only for the matching vanilla condition and random factory.
 *
 * <p>Positions at or below the lower bound pass and those at or above the upper bound fail. Between them,
 * the position and factory seeds reproduce the native draw without allocating a generator. The last position's
 * answer is reused, and no mutable random sequence is consumed.
 */
public final class PositionalGradientCondition implements SurfaceRules.Condition {

    private final SurfaceContextAccessor context;
    private final int lower;
    private final int upper;
    private final long seedLo;
    private final long seedHi;
    private boolean present;
    private int lastX;
    private int lastY;
    private int lastZ;
    private boolean result;

    public PositionalGradientCondition(SurfaceContextAccessor context, int lower, int upper, long seedLo, long seedHi) {

        this.context = context;
        this.lower = lower;
        this.upper = upper;
        this.seedLo = seedLo;
        this.seedHi = seedHi;
    }

    public static float firstFloat(long seedLo, long seedHi, int x, int y, int z) {

        long low = Mth.getSeed(x, y, z) ^ seedLo;
        long high = seedHi;
        if ((low | high) == 0) {
            low = -7046029254386353131L;
            high = 7640891576956012809L;
        }

        long value = Long.rotateLeft(low + high, 17) + low;
        return (float) (value >>> 40) * 0x1.0p-24F;
    }

    @Override
    public boolean test() {

        int x = context.rtg$x();
        int y = context.rtg$y();
        int z = context.rtg$z();
        if (present && x == lastX && y == lastY && z == lastZ) {
            return result;
        }

        if (y <= lower) {
            result = true;
        }
        else if (y >= upper) {
            result = false;
        }
        else {
            double chance = Mth.map(y, lower, upper, 1.0, 0.0);
            result = firstFloat(seedLo, seedHi, x, y, z) < chance;
        }

        lastX = x;
        lastY = y;
        lastZ = z;
        present = true;
        return result;
    }
}
