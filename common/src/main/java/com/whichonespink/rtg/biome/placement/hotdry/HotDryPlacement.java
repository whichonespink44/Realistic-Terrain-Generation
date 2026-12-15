package com.whichonespink.rtg.biome.placement.hotdry;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.hotdry.HotDryTerrainQueries.Context;
import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Refines eligible hot and dry source biomes using regional host rules and neighbouring candidates.
 * Definitions supply the participating biomes, host catalogue, badlands variants and steep-terrain fallback.
 * Inputs and neighbour probes use horizontal block coordinates.
 *
 * <p>A nine-point vote can replace a weakly supported host, with height and slope guards for the configured
 * slope-limited biome. A denser five-by-five vote then handles steep faces and thin badlands remnants.
 * Refinement reads raw host candidates rather than recursively refining its neighbours. Equal refinement
 * totals retain the first candidate encountered in neighbour order.
 *
 * <p>Ineligible sources return unchanged. Eligible results are cached per thread and sampler, with the original
 * choice checked before reuse. The owner clears terrain and column caches when sampler identity changes.
 * The initial-biome callback must remain consistent while cached decisions are reused.
 */
public final class HotDryPlacement {

    private static final int COLUMN_CACHE_LIMIT = 8192;
    private static final int VOTE_SPACING = 128;
    private static final int REFINEMENT_SPACING = 64;
    private static final long REGION_SALT = 0x4452594c414e44L;

    public HotDryPlacement() {

        this(PlacementDefinitions.baseline());
    }

    public HotDryPlacement(PlacementDefinitions definitions) {

        SLOPE_LIMITED = definitions.definition("biome_relationships", BiomeRelationships.class).role(
            "slope_limited_dry");
        BADLANDS = definitions.definition("biome_relationships", BiomeRelationships.class).group("badlands_variants");
        BIOMES = definitions.definition("biome_relationships", BiomeRelationships.class).group("hot_dry_sources");
        HOSTS = definitions.definition("hot_dry_hosts", PlacementCatalogue.class);
        STEEP_FALLBACK = definitions.definition("hot_dry_steep_fallback", PlacementCatalogue.class);
        COMPETITION = HOSTS.hasCompetition();
    }

    private final String SLOPE_LIMITED;
    private final Set<String> BADLANDS;
    public final Set<String> BIOMES;
    private final PlacementCatalogue HOSTS;
    private final PlacementCatalogue STEEP_FALLBACK;
    private final boolean COMPETITION;

    private record SelectionContext(Context regional, long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return regional.value(signal);
        }
    }

    private record Saved(BiomeChoice original, BiomeChoice result) {

    }

    private static final class Cache {

        Climate.Sampler sampler;
        final HotDryTerrainQueries.Cache terrain = new HotDryTerrainQueries.Cache();
        final Map<Long, Saved> columns = new HashMap<>();
    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler sampler) {

        var cache = local.get();
        if (cache.sampler != sampler) {
            cache.terrain.clear();
            cache.columns.clear();
            cache.sampler = sampler;
        }

        return cache;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private Context context(Climate.Sampler sampler, int x, int z) {

        return HotDryTerrainQueries.context(cache(sampler).terrain, sampler, x, z);
    }

    /**
     * Smoothed neighbourhood steepness, independent of individual block steps.
     */
    public double desertSlope(Climate.Sampler sampler, int x, int z) {

        return HotDryTerrainQueries.desertSlope(cache(sampler).terrain, sampler, x, z);
    }

    private boolean badlands(String biome) {

        return BADLANDS.contains(biome);
    }

    private BiomeChoice refine(Climate.Sampler sampler, int x, int z, BiomeChoice result,
                               BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        boolean steepDesert = result.biome().equals(SLOPE_LIMITED) && desertSlope(sampler, x, z) > .48;
        if (!steepDesert && !badlands(result.biome())) {
            return result;
        }

        var votes = new LinkedHashMap<String, Integer>();

        // Denser support catches narrow ribbons which a 3x3 vote can mistake for an interior.
        // Consult raw candidates only. Never recurse through apply or refine.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int neighbourX = x + dx * REFINEMENT_SPACING;
                int neighbourZ = z + dz * REFINEMENT_SPACING;
                if (!BIOMES.contains(originalAt.apply(neighbourX, neighbourZ).biome())) {
                    continue;
                }

                String biome = candidate(sampler, neighbourX, neighbourZ).biome();
                if (steepDesert ? !biome.equals(SLOPE_LIMITED) : badlands(biome)) {
                    votes.merge(biome, 1, Integer::sum);
                }
            }
        }

        String winner = null;
        int best = 0;

        // Equal totals retain the first candidate encountered in neighbour order.
        for (var entry : votes.entrySet()) {
            if (entry.getValue() > best) {
                winner = entry.getKey();
                best = entry.getValue();
            }
        }

        if (steepDesert) {

            // Continue established neighbouring dry-country identity onto the face.
            // A steep bank inside an otherwise entirely sandy region uses the regional fallback.
            if (winner != null) {
                return choice(winner);
            }

            var regional = context(sampler, x, z);
            return choice(STEEP_FALLBACK.select(regional));
        }

        if (votes.getOrDefault(result.biome(), 0) < 9 && best >= 13) {
            return choice(winner);
        }

        return result;
    }

    private BiomeChoice choice(String biome) {

        String family = HOSTS.family(biome);
        if (family == null) {
            throw new IllegalStateException("Undefined hot/dry candidate: " + biome);
        }

        return new BiomeChoice(biome, family, "Regional hot/dry host with landform and neighbour support");
    }

    private BiomeChoice choice(PlacementCandidate candidate) {

        return new BiomeChoice(candidate.runtimeBiome(), candidate.family(),
            "Regional hot/dry host with landform and neighbour support");
    }

    private BiomeChoice candidate(Climate.Sampler sampler, int x, int z) {

        Context regional = context(sampler, x, z);
        if (!COMPETITION) {
            return choice(HOSTS.select(regional));
        }

        var routing = RiverRouting.requireSeeded(sampler.weirdness(),
            "Missing seeded hot/dry selection field");
        long region = RegionalChoice.key(routing.woodlands().species().seed() ^ REGION_SALT,
            x, z, regional.temperature(), regional.humidity());
        return choice(HOSTS.select(new SelectionContext(regional, region)));
    }

    /**
     * Refines eligible sources. Neighbour callbacks must return initial choices before hot/dry refinement.
     */
    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, BiomeChoice original,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        if (!BIOMES.contains(original.biome())) {
            return original;
        }

        var cache = cache(sampler);
        long key = key(x, z);
        var saved = cache.columns.get(key);
        if (saved != null && saved.original.equals(original)) {
            return saved.result;
        }

        var centre = candidate(sampler, x, z);
        var votes = new LinkedHashMap<String, Integer>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int neighbourX = x + dx * VOTE_SPACING;
                int neighbourZ = z + dz * VOTE_SPACING;
                if (BIOMES.contains(originalAt.apply(neighbourX, neighbourZ).biome())) {
                    votes.merge(candidate(sampler, neighbourX, neighbourZ).biome(), 1, Integer::sum);
                }
            }
        }

        var result = centre;
        if (votes.getOrDefault(centre.biome(), 0) < 3) {
            var regional = context(sampler, x, z);
            for (var entry : votes.entrySet()) {
                if (entry.getValue() >= 5) {

                    // Continuity does not spread low desert onto sustained steep/high terrain.
                    if (entry.getKey().equals(SLOPE_LIMITED)
                        && (regional.height() > 130 || regional.slope() > .42)) {
                        continue;
                    }

                    result = choice(entry.getKey());
                    break;
                }
            }
        }

        result = refine(sampler, x, z, result, originalAt);
        if (cache.columns.size() >= COLUMN_CACHE_LIMIT) {
            cache.columns.clear();
        }

        cache.columns.put(key, new Saved(original, result));
        return result;
    }
}
