package com.whichonespink.rtg.generation.noise;

import it.unimi.dsi.fastutil.Hash;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Supplies expression hashes and equality for DensityWrapperCache.
 *
 * <p>Known immutable native arithmetic and marker nodes are hashed recursively. Identity-based scratch
 * memoisation avoids repeatedly traversing shared nodes during preparation. Other density types retain
 * their own hashCode and equals behaviour.
 *
 * <p>Releasing scratch storage drops graph references, not the hashing rules. Later lookups must produce
 * the same hashes so persistent wrapper entries remain reachable.
 */
final class DensityExpressionHashes implements Hash.Strategy<DensityFunction> {

    private static final String PREFIX = "net.minecraft.world.level.levelgen.DensityFunctions$";
    private int initialEntries;
    private boolean preparing = true;
    private DensityHashTable hashes;

    DensityExpressionHashes(int entries) {

        initialEntries = entries;
        hashes = DensityHashTable.acquire(entries);
    }

    int size() {

        if (hashes == null) {
            return 0;
        }

        return hashes.size();
    }

    void setExpectedEntries(int entries) {

        initialEntries = entries;
    }

    void beginPreparation() {

        preparing = true;
    }

    void release() {

        DensityHashTable finished = hashes;
        hashes = null;
        preparing = false;
        if (finished != null) {
            finished.release();
        }
    }

    @Override
    public int hashCode(DensityFunction function) {

        if (function == null) {
            return 0;
        }

        // Limit recursive hashing to immutable native records. Mod functions keep their hashCode.
        String name = function.getClass().getName();
        boolean arithmetic = name.equals(PREFIX + "Ap2") || name.equals(PREFIX + "MulOrAdd");
        boolean marker = name.equals(PREFIX + "Marker");
        if (!arithmetic && !marker) {
            return function.hashCode();
        }

        if (preparing) {
            if (hashes == null) {
                hashes = DensityHashTable.acquire(initialEntries);
            }

            int found = hashes.getInt(function);
            if (found != 0 || hashes.containsKey(function)) {
                return found;
            }
        }

        int result;
        if (arithmetic) {
            DensityFunctions.TwoArgumentSimpleFunction expression =
                (DensityFunctions.TwoArgumentSimpleFunction) function;
            result = expression.type().hashCode();
            if (function instanceof DensityFunctions.MulOrAdd constant) {

                // Match the constant node hash without allocating argument1().
                result = 31 * result + Double.hashCode(constant.argument());
            }
            else {
                result = 31 * result + hashCode(expression.argument1());
            }

            result = 31 * result + hashCode(expression.argument2());
            result = 31 * result + Double.hashCode(expression.minValue());
            result = 31 * result + Double.hashCode(expression.maxValue());
        }
        else {
            DensityFunctions.MarkerOrMarked expression = (DensityFunctions.MarkerOrMarked) function;
            result = 31 * expression.type().hashCode() + hashCode(expression.wrapped());
        }

        // Late lookups must use the same hash recipe, even after scratch storage is released.
        if (preparing) {
            hashes.put(function, result);
        }

        return result;
    }

    @Override
    public boolean equals(DensityFunction first, DensityFunction second) {

        return first == second || first != null && first.equals(second);
    }
}
