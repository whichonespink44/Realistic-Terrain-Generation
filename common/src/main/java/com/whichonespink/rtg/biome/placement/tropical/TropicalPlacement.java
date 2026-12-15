package com.whichonespink.rtg.biome.placement.tropical;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementEligibility;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.tropical.TropicalTerrainQueries.Context;
import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Refines existing tropical biomes and expands tropical hosts into eligible rugged land. Definitions supply
 * the source groups, host catalogue, expansion conditions and the variant that needs a supported interior.
 * Horizontal coordinates are block coordinates.
 *
 * <p>Existing tropical sources bypass the expansion gate. New expansion sites must pass that gate and have
 * enough eligible candidates in a nine-point neighbourhood. Host voting can replace a weakly supported centre,
 * while the interior variant has additional support and slope requirements. Expansion into rugged sources
 * keeps the hills family even when the selected host belongs to another family in the catalogue.
 *
 * <p>Neighbour callbacks must return initial biome choices, before tropical refinement. Each instance owns
 * thread-local terrain and column caches that clear when sampler identity changes. Column entries include
 * rejected results and are reused only for an equal original choice. Callback behaviour must stay consistent
 * while cached decisions are reused. A null result leaves the caller's non-tropical path in control.
 */
public final class TropicalPlacement {

    private static final int COLUMN_CACHE_LIMIT = 8192;
    private static final int VOTE_SPACING = 128;
    private static final long REGION_SALT = 0x54524f504943L;

    public TropicalPlacement() {

        this(PlacementDefinitions.baseline());
    }

    public TropicalPlacement(PlacementDefinitions definitions) {

        SUPPORTED_INTERIOR = definitions.definition("biome_relationships", BiomeRelationships.class).role(
            "supported_tropical");
        INTERIOR_FALLBACK = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "tropical_interior_fallback");
        BIOMES = definitions.definition("biome_relationships", BiomeRelationships.class).group("tropical_sources");
        RUGGED = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "tropical_expansion_sources");
        HOSTS = definitions.definition("tropical_hosts", PlacementCatalogue.class);
        EXPANSION = definitions.definition("tropical_expansion", PlacementEligibility.class);
        COMPETITION = HOSTS.hasCompetition();
    }

    private final String SUPPORTED_INTERIOR;
    private final PlacementCandidate INTERIOR_FALLBACK;
    public final Set<String> BIOMES;
    public final Set<String> RUGGED;
    private final PlacementCatalogue HOSTS;
    private final PlacementEligibility EXPANSION;
    private final boolean COMPETITION;

    private record SelectionContext(Context regional, long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return regional.value(signal);
        }
    }

    /**
     * Local climate is sampled only when the expansion conditions request it.
     */
    private record ExpansionContext(Context regional, Climate.Sampler sampler, int x, int z)
        implements PlacementContext, DensityFunction.FunctionContext {

        public int blockX() {

            return x;
        }

        public int blockY() {

            return 128;
        }

        public int blockZ() {

            return z;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case LOCAL_TEMPERATURE -> sampler.temperature().compute(this);
                case LOCAL_HUMIDITY -> sampler.humidity().compute(this);
                default -> regional.value(signal);
            };
        }
    }

    private record Saved(BiomeChoice original, BiomeChoice result) {

    }

    private static final class Cache {

        Climate.Sampler sampler;
        final TropicalTerrainQueries.Cache terrain = new TropicalTerrainQueries.Cache();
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

        return TropicalTerrainQueries.context(cache(sampler).terrain, sampler, x, z);
    }

    private String candidate(Climate.Sampler sampler, int x, int z, BiomeChoice original) {

        boolean existing = BIOMES.contains(original.biome());
        if (!existing && !RUGGED.contains(original.biome())) {
            return null;
        }

        var regional = context(sampler, x, z);

        // Existing tropical sources bypass the expansion gate. New sites must pass its configured conditions.
        if (!existing && !EXPANSION.matches(new ExpansionContext(regional, sampler, x, z))) {
            return null;
        }

        if (!COMPETITION) {
            return HOSTS.select(regional).runtimeBiome();
        }

        var routing = RiverRouting.requireSeeded(sampler.weirdness(),
            "Missing seeded tropical selection field");
        long region = RegionalChoice.key(routing.woodlands().species().seed() ^ REGION_SALT,
            x, z, regional.species(), regional.humidity());
        return HOSTS.select(new SelectionContext(regional, region)).runtimeBiome();
    }

    /**
     * Null leaves the established non-tropical placement pipeline in control.
     */
    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, BiomeChoice original,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        if (!BIOMES.contains(original.biome()) && !RUGGED.contains(original.biome())) {
            return null;
        }

        var cache = cache(sampler);
        long key = key(x, z);
        var saved = cache.columns.get(key);
        if (saved != null && saved.original.equals(original)) {
            return saved.result;
        }

        String centre = candidate(sampler, x, z, original);
        BiomeChoice result = null;
        if (centre != null) {
            var votes = new LinkedHashMap<String, Integer>();
            int support = 0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int neighbourX = x + dx * VOTE_SPACING;
                    int neighbourZ = z + dz * VOTE_SPACING;
                    String neighbour = candidate(sampler, neighbourX, neighbourZ,
                        originalAt.apply(neighbourX, neighbourZ));
                    if (neighbour != null) {
                        support++;
                        votes.merge(neighbour, 1, Integer::sum);
                    }
                }
            }

            // Do not seed an isolated tropical patch from one newly eligible rugged location.
            if (BIOMES.contains(original.biome()) || support >= 5) {
                String winner = centre;
                int centreVotes = votes.getOrDefault(centre, 0);
                if (centreVotes < 3) {
                    for (var entry : votes.entrySet()) {

                        // Abstaining neighbours must not protect a candidate supported only by itself.
                        boolean supportedMajority = centreVotes == 1 && entry.getValue() >= 3
                            && entry.getValue() * 2 > support;
                        if (entry.getValue() >= 5 || supportedMajority) {
                            winner = entry.getKey();
                            break;
                        }
                    }
                }

                // The configured interior variant needs broad support and gentler terrain, otherwise use its fallback.
                if (winner.equals(SUPPORTED_INTERIOR)
                    && (votes.getOrDefault(SUPPORTED_INTERIOR, 0) < 5
                    || context(sampler, x, z).slope() >= .45)) {
                    winner = INTERIOR_FALLBACK.runtimeBiome();
                }

                String family = HOSTS.family(winner);
                if (RUGGED.contains(original.biome())) {
                    family = "H";
                }

                result = new BiomeChoice(winner, family,
                    "Regional tropical host with climate, terrain and neighbour support");
            }
        }

        if (cache.columns.size() >= COLUMN_CACHE_LIMIT) {
            cache.columns.clear();
        }

        cache.columns.put(key, new Saved(original, result));
        return result;
    }
}
