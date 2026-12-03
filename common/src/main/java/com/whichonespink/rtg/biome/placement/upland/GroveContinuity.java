package com.whichonespink.rtg.biome.placement.upland;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;

/**
 * Retains the configured grove biome only where nearby regional choices provide a connected interior.
 * It checks the four corners of the containing 64-block cell and searches cardinally connected grove samples
 * until the configured support count is reached or the connected samples run out.
 *
 * <p>If no corner has enough support, a neighbourhood vote chooses a related non-grove biome, or the configured
 * fallback when no alternative receives a vote. Ties retain the first biome encountered. This is a bounded
 * support test, not a measurement of the grove's full area or its generated vegetation.
 *
 * <p>The regional callback must return choices before this correction. UplandPlacement owns the supplied
 * interior cache and clears it when sampler identity changes. Keys contain only coordinates, so the callbacks
 * and policy must remain consistent while entries are reused. Discovered grove samples share the search result.
 */
final class GroveContinuity {

    interface RegionLookup {

        BiomeChoice select(Climate.Sampler sampler, int x, int z,
                           BiFunction<Integer, Integer, BiomeChoice> originalAt,
                           BiFunction<Integer, Integer, BiomeChoice> woodlandAt);
    }

    private final String CONNECTED_INTERIOR;
    private final PlacementCandidate INTERIOR_FALLBACK;
    private final Set<String> ELIGIBLE;
    private final Set<String> relatedBiomes;
    private final int minimumConnectedSamples;
    private final RegionLookup regions;

    GroveContinuity(String connectedInterior, PlacementCandidate interiorFallback, Set<String> eligible,
                    Set<String> relatedBiomes, int minimumConnectedSamples, RegionLookup regions) {

        CONNECTED_INTERIOR = connectedInterior;
        INTERIOR_FALLBACK = interiorFallback;
        ELIGIBLE = eligible;
        this.relatedBiomes = relatedBiomes;
        this.minimumConnectedSamples = minimumConnectedSamples;
        this.regions = regions;
    }

    private boolean interior(Map<Long, Boolean> interiors, Climate.Sampler s, int x, int z,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt,
                             BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        long key = key(x, z);
        var known = interiors.get(key);
        if (known != null) {
            return known;
        }

        if (!regions.select(s, x, z, originalAt, woodlandAt).biome().equals(CONNECTED_INTERIOR)) {
            return false;
        }

        var seen = new HashSet<Long>();
        var todo = new ArrayDeque<int[]>();
        seen.add(key);
        todo.add(new int[]{x, z});
        boolean enough = false;

        // Stop at the configured connected-sample count. This tests support rather than total grove area.
        while (!todo.isEmpty() && seen.size() < minimumConnectedSamples) {
            var p = todo.remove();
            for (int[] d : new int[][]{{-64, 0}, {64, 0}, {0, -64}, {0, 64}}) {
                int xx = p[0] + d[0], zz = p[1] + d[1];
                long k = key(xx, zz);
                if (!seen.contains(k) && regions.select(s, xx, zz, originalAt, woodlandAt).biome().equals(CONNECTED_INTERIOR)) {
                    seen.add(k);
                    todo.add(new int[]{xx, zz});
                    if (seen.size() >= minimumConnectedSamples) {
                        break;
                    }
                }
            }
        }

        enough = seen.size() >= minimumConnectedSamples;
        if (interiors.size() >= 8192) {
            interiors.clear();
        }

        for (long k : seen) {
            interiors.put(k, enough);
        }

        return enough;
    }

    BiomeChoice apply(Map<Long, Boolean> interiors, Climate.Sampler s, int x, int z, BiomeChoice cherry,
                      BiFunction<Integer, Integer, BiomeChoice> originalAt,
                      BiFunction<Integer, Integer, BiomeChoice> woodlandAt) {

        int gx = Math.floorDiv(x, 64) * 64, gz = Math.floorDiv(z, 64) * 64;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                if (interior(interiors, s, gx + dx * 64, gz + dz * 64, originalAt, woodlandAt)) {
                    return cherry;
                }
            }
        }

        var votes = new LinkedHashMap<String, Integer>();
        var choices = new HashMap<String, BiomeChoice>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var c = regions.select(s, gx + dx * 64, gz + dz * 64, originalAt, woodlandAt);
                if (!c.biome().equals(CONNECTED_INTERIOR) && (ELIGIBLE.contains(c.biome()) || relatedBiomes.contains(
                    c.biome()))) {
                    votes.merge(c.biome(), 1, Integer::sum);
                    choices.put(c.biome(), c);
                }
            }
        }

        String winner = null;
        int best = 0;
        for (var entry : votes.entrySet()) {
            if (entry.getValue() > best) {
                winner = entry.getKey();
                best = entry.getValue();
            }
        }

        return winner == null ? choice(INTERIOR_FALLBACK.runtimeBiome(), INTERIOR_FALLBACK.family(),
            "Suitable open shoulder without a supported grove interior") : choices.get(winner);
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static BiomeChoice choice(String biome, String family, String reason) {

        return new BiomeChoice(biome, family, reason);
    }
}
