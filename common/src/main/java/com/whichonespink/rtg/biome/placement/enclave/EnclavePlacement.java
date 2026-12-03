package com.whichonespink.rtg.biome.placement.enclave;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementConditions;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;

/**
 * Evaluates biome pockets inside a host using a compiled EnclaveDefinition. It checks the one grid site
 * assigned to the queried block position, offsets that site with noise, and tests its centre and surrounding
 * host support. It doesn't search neighbouring sites for an alternative pocket.
 *
 * <p>Site position and eligibility are cached by grid coordinates. Radius is evaluated from the context at
 * each queried position, not from the cached site centre. A matching position receives the definition's
 * stored candidate. Other positions return null so the caller can retain the host.
 *
 * <p>The caller must supply hosts before enclave replacement and initial biome choices to avoid recursive
 * final selection. Each evaluator belongs to one geography and thread. Its cache doesn't detect sampler or
 * callback changes, so the owner must clear it when those inputs change. The whole map clears at its size limit.
 */
public final class EnclavePlacement {

    /**
     * Sampling supplied by the owning placement stage. Coordinates are block coordinates, and hosts must
     * exclude enclave replacements.
     */
    public interface Geography {

        PlacementContext context(int x, int z);

        String host(int x, int z);

        double noise(EnclaveDefinition.Noise noise, int x, int z);
    }

    private record Site(int x, int z, boolean eligible) {

    }

    private final EnclaveDefinition definition;
    private final Map<Long, Site> sites = new HashMap<>();

    /**
     * One evaluator per geography/sampler/thread. Never share its mutable cache across threads.
     */
    public EnclavePlacement(EnclaveDefinition definition) {

        this.definition = definition;
    }

    /**
     * Drops cached sites before this evaluator is reused with different sampling or initial-biome inputs.
     */
    public void clear() {

        sites.clear();
    }

    /**
     * Null means preserve the pre-enclave host. The output object is precompiled.
     */
    public PlacementCandidate select(String host, int x, int z, Geography geography,
                                     BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        var d = definition;
        if (!host.equals(d.host)) {
            return null;
        }

        int gx = Math.floorDiv(x + d.offset, d.spacing) * d.spacing;
        int gz = Math.floorDiv(z + d.offset, d.spacing) * d.spacing;
        long key = ((long) gx << 32) ^ (gz & 0xffffffffL);
        var site = sites.get(key);
        if (site == null) {
            int cx = gx + (int) (d.jitterX.amplitude() * geography.noise(d.jitterX.noise(), gx + d.jitterX.offsetX(), gz + d.jitterX.offsetZ()));
            int cz = gz + (int) (d.jitterZ.amplitude() * geography.noise(d.jitterZ.noise(), gx + d.jitterZ.offsetX(), gz + d.jitterZ.offsetZ()));
            boolean eligible = PlacementConditions.all(d.conditions, geography.context(cx, cz))
                && d.eligibleOriginalBiomes.contains(originalAt.apply(cx, cz).biome()) && geography.host(cx, cz).equals(d.host);
            int hosts = 0, land = 0;
            if (eligible) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int xx = cx + dx * d.surroundSpacing, zz = cz + dz * d.surroundSpacing;
                        if (geography.host(xx, zz).equals(d.host)) {
                            hosts++;
                        }

                        if (d.eligibleOriginalBiomes.contains(originalAt.apply(xx, zz).biome())) {
                            land++;
                        }
                    }
                }
            }

            eligible = eligible && hosts >= d.minHostSamples && land >= d.minEligibleSamples;
            site = new Site(cx, cz, eligible);
            if (sites.size() >= 2048) {
                sites.clear();
            }

            sites.put(key, site);
        }

        double radius = d.radiusBase + d.radiusVariation * Math.clamp(geography.context(x, z).value(d.radiusSignal), d.radiusMin, d.radiusMax);
        return site.eligible && Math.hypot(x - site.x, z - site.z) < radius ? d.output : null;
    }
}
