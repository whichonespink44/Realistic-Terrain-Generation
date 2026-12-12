package com.whichonespink.rtg.biome.placement.wetland;

import java.util.LinkedHashMap;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.wetland.WetlandTerrainQueries.Context;
import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Chooses a biome from the wetland host catalogue after WetlandPlacement accepts the site. Selection combines
 * regional terrain inputs with the surrounding variant-support count. Catalogues with alternatives also use
 * a deterministic region key derived from the seeded woodland field and local regional climate.
 *
 * <p>When competition is enabled, neighbouring suitable sites can support a different variant at a marginal
 * boundary. The vote checks support across both axes, blends the winning sites' contexts and moves the centre's
 * inputs towards that blend within fixed limits. The catalogue must then choose the proposed variant using
 * the centre's original competition region, or the centre keeps its original choice.
 *
 * <p>WetlandPlacement supplies the sampled contexts and caches the final column decision. This class owns no
 * terrain cache. Neighbour votes reuse the centre's variant-support count rather than recounting support for
 * each neighbour.
 */
final class WetlandVariants {

    private static final int VOTE_SPACING = 64;
    private static final long REGION_SALT = 0x5745544c414e44L;

    private final PlacementCatalogue HOSTS;
    private final boolean COMPETITION;
    private final PlacementTrace trace;

    WetlandVariants(PlacementCatalogue hosts, boolean competition, PlacementTrace trace) {

        HOSTS = hosts;
        COMPETITION = competition;
        this.trace = trace;
    }

    private record SelectionContext(Context regional, int variantSupport, long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return signal == Signal.VARIANT_SUPPORT ? variantSupport : regional.value(signal);
        }
    }

    PlacementCandidate select(Climate.Sampler sampler, int x, int z, Context context,
                              int variantSupport) {

        long region = 0;
        if (COMPETITION) {
            var routing = RiverRouting.requireSeeded(sampler.weirdness(),
                "Missing seeded wetland selection field");
            region = RegionalChoice.key(routing.woodlands().species().seed() ^ REGION_SALT,
                x, z, context.temperature(), context.humidity());
        }

        return HOSTS.select(new SelectionContext(context, variantSupport, region));
    }

    /**
     * Uses a nine-slot grid in x-then-z order. Null entries abstain, and slot four must contain the centre.
     */
    PlacementCandidate coherentVariant(Climate.Sampler sampler, int x, int z,
                                       int variantSupport, Context[] contexts,
                                       PlacementCandidate centre) {

        var votes = new LinkedHashMap<PlacementCandidate, Integer>();
        PlacementCandidate[] choices = new PlacementCandidate[9];
        int participants = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int index = (dx + 1) * 3 + dz + 1;
                Context context = contexts[index];
                if (context != null) {
                    var candidate = select(sampler, x + dx * VOTE_SPACING, z + dz * VOTE_SPACING, context, variantSupport);
                    choices[index] = candidate;
                    votes.put(candidate, votes.getOrDefault(candidate, 0) + 1);
                    participants++;
                }
            }
        }

        int centreVotes = votes.getOrDefault(centre, 0);
        if (centreVotes >= 4) {
            return centre;
        }

        for (var entry : votes.entrySet()) {
            var winner = entry.getKey();
            int count = entry.getValue();
            if (winner.equals(centre) || count < 3 || count * 2 <= participants - 1) {
                continue;
            }

            // Count neighbours, not the centre voting for itself. Require support across both axes.
            int minX = 3;
            int maxX = -1;
            int minZ = 3;
            int maxZ = -1;
            for (int i = 0; i < choices.length; i++) {
                if (i != 4 && winner.equals(choices[i])) {
                    minX = Math.min(minX, i / 3);
                    maxX = Math.max(maxX, i / 3);
                    minZ = Math.min(minZ, i % 3);
                    maxZ = Math.max(maxZ, i % 3);
                }
            }

            if (minX == maxX || minZ == maxZ) {
                continue;
            }

            Context interior = null;
            int samples = 0;
            for (int i = 0; i < choices.length; i++) {
                if (winner.equals(choices[i])) {
                    samples++;
                    if (interior == null) {
                        interior = contexts[i];
                    }
                    else {
                        interior = interior.mix(contexts[i], 1.0 / samples);
                    }
                }
            }

            Context boundary = boundaryContext(contexts[4], interior);

            // Retain the centre's competition region while softening marginal eligibility.
            var routing = RiverRouting.requireSeeded(sampler.weirdness(),
                "Missing seeded wetland selection field");
            Context localContext = contexts[4];
            long region = RegionalChoice.key(routing.woodlands().species().seed() ^ REGION_SALT,
                x, z, localContext.temperature(), localContext.humidity());
            var allowed = HOSTS.select(new SelectionContext(boundary, variantSupport, region));
            if (winner.equals(allowed)) {
                if (trace != null && trace.at(x, z)) {
                    trace.add("wetland_continuity", "from", centre.runtimeBiome(), "to", winner.runtimeBiome(),
                        "centre_support", centreVotes, "winner_support", count, "participants", participants);
                }

                return winner;
            }
        }

        return centre;
    }

    private static Context boundaryContext(Context centre, Context interior) {

        return new Context(
            boundaryValue(centre.temperature(), interior.temperature(), 0.02),
            boundaryValue(centre.humidity(), interior.humidity(), 0.03),
            boundaryValue(centre.height(), interior.height(), 2.0),
            centre.slope() + Math.clamp(interior.slope() - centre.slope(), -0.075, 0.075),
            boundaryValue(centre.wet(), interior.wet(), 0.05),
            boundaryValue(centre.water(), interior.water(), 0.10));
    }

    private static double boundaryValue(double centre, double interior, double limit) {

        double difference = (interior - centre) * 0.5;
        return centre + Math.clamp(difference, -limit, limit);
    }
}
