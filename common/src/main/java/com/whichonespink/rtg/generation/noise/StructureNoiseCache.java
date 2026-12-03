package com.whichonespink.rtg.generation.noise;

import java.util.ArrayList;
import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * Reuses prepared NoiseChunks across compatible structure column queries within a height-cache scope.
 *
 * <p>StructureNoiseQueryMixin leases a sampler while vanilla still performs the column interpolation.
 * Reuse requires matching constructor inputs, including identity for bound world objects and equality
 * for NoiseSettings. An active lease isn't available to nested queries.
 *
 * <p>Only successfully completed queries return a sampler to the bounded pool. Closing a query restores
 * the previous thread-local query, and failed queries discard their sampler. StructureNoiseCounterMixin
 * advances reused samplers' interpolation counters to avoid stale CacheOnce hits.
 */
public final class StructureNoiseCache {

    private static final int MAX_IDLE_SAMPLERS = 8;
    private static final ThreadLocal<Query> CURRENT = new ThreadLocal<>();
    private final List<Entry> available = new ArrayList<>(MAX_IDLE_SAMPLERS);

    public Query openQuery() {

        return new Query(this);
    }

    public static NoiseChunk acquire(int count, RandomState random, int x, int z, NoiseSettings noise,
                                     DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings,
                                     Aquifer.FluidPicker fluids, Blender blender, Operation<NoiseChunk> original) {

        Query query = CURRENT.get();
        if (query == null || query.entry != null) {
            return original.call(count, random, x, z, noise, beardifier, settings, fluids, blender);
        }

        List<Entry> entries = query.owner.available;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry entry = entries.get(i);
            if (entry.matches(count, random, x, z, noise, beardifier, settings, fluids, blender)) {
                entries.remove(i);
                query.entry = entry;
                return entry.chunk;
            }
        }

        NoiseChunk chunk = original.call(count, random, x, z, noise, beardifier, settings, fluids, blender);
        query.entry = new Entry(count, random, x, z, noise, beardifier, settings, fluids, blender, chunk);
        return chunk;
    }

    public static boolean reusing(NoiseChunk chunk) {

        Query query = CURRENT.get();
        return query != null && query.entry != null && query.entry.chunk == chunk && query.entry.used;
    }

    private record Entry(int count, RandomState random, int x, int z, NoiseSettings noise,
                         DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings,
                         Aquifer.FluidPicker fluids, Blender blender, NoiseChunk chunk, boolean used) {

        private Entry(int count, RandomState random, int x, int z, NoiseSettings noise,
                      DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings,
                      Aquifer.FluidPicker fluids, Blender blender, NoiseChunk chunk) {

            this(count, random, x, z, noise, beardifier, settings, fluids, blender, chunk, false);
        }

        private boolean matches(int count, RandomState random, int x, int z, NoiseSettings noise,
                                DensityFunctions.BeardifierOrMarker beardifier, NoiseGeneratorSettings settings,
                                Aquifer.FluidPicker fluids, Blender blender) {

            return this.count == count && this.random == random && this.x == x && this.z == z
                && this.noise.equals(noise) && this.beardifier == beardifier && this.settings == settings
                && this.fluids == fluids && this.blender == blender;
        }

        private Entry reusable() {

            if (used) {
                return this;
            }

            return new Entry(count, random, x, z, noise, beardifier, settings, fluids, blender, chunk, true);
        }
    }

    public static final class Query implements AutoCloseable {

        private final StructureNoiseCache owner;
        private final Query previous;
        private Entry entry;
        private boolean completed;

        private Query(StructureNoiseCache owner) {

            this.owner = owner;
            previous = CURRENT.get();
            CURRENT.set(this);
        }

        public void complete() {

            completed = true;
        }

        @Override
        public void close() {

            // Failed or still-active samplers must never enter the pool.
            if (completed && entry != null) {
                if (owner.available.size() == MAX_IDLE_SAMPLERS) {
                    owner.available.removeFirst();
                }

                owner.available.add(entry.reusable());
            }

            if (previous == null) {
                CURRENT.remove();
            }
            else {
                CURRENT.set(previous);
            }
        }
    }
}
