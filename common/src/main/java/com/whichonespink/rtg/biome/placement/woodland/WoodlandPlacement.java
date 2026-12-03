package com.whichonespink.rtg.biome.placement.woodland;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.enclave.EnclaveDefinition;
import com.whichonespink.rtg.biome.placement.enclave.EnclavePlacement;
import com.whichonespink.rtg.biome.placement.helper.NeighbourSupport;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.maritime.CoastalDefinition;
import com.whichonespink.rtg.biome.placement.woodland.WoodlandTerrainQueries.Context;

/**
 * Refines eligible initial biomes into woodland or open-country hosts, then applies enclave replacements.
 * Placement definitions supply the eligible source biomes, host rules and enclave policy. Inputs and neighbour
 * probes use horizontal block coordinates.
 *
 * <p>Host selection uses the regional context supplied by WoodlandTerrainQueries. A nine-point vote keeps
 * supported hosts and only replaces weak support with an eligible, clearly stronger neighbour. Enclave checks
 * read these hosts before enclave replacement and use initial biome callbacks, avoiding recursive final choices.
 *
 * <p>Each instance owns thread-local terrain, host, enclave and final-column caches. All are cleared when
 * sampler identity changes. Host slot collisions replace old entries, while the column map clears at its limit.
 * Definitions and the initial-biome callback must remain consistent while those cached decisions are reused.
 */
public final class WoodlandPlacement {

    private static final int HOST_CACHE_SIZE = 4096;
    private static final int COLUMN_CACHE_LIMIT = 8192;
    private static final int VOTE_SPACING = 160;

    private final CoastalDefinition coast;

    public WoodlandPlacement() {

        this(PlacementDefinitions.baseline());
    }

    public WoodlandPlacement(PlacementDefinitions definitions) {

        BIOMES = definitions.definition("biome_relationships", BiomeRelationships.class).group("woodland_sources");
        HOSTS = definitions.definition("woodland_hosts", PlacementCatalogue.class);
        COMPETITION = HOSTS.hasCompetition();
        ENCLAVE = definitions.definition("woodland_enclave", EnclaveDefinition.class);
        coast = definitions.definition("coastal_policy", CoastalDefinition.class);
    }

    public final Set<String> BIOMES;
    private final PlacementCatalogue HOSTS;
    private final boolean COMPETITION;
    private final EnclaveDefinition ENCLAVE;

    private final class Cache implements EnclavePlacement.Geography {

        Climate.Sampler sampler;

        // Key checks distinguish colliding host slots. Null values mark empty slots.
        final long[] hostKeys = new long[HOST_CACHE_SIZE];
        final String[] hostValues = new String[HOST_CACHE_SIZE];
        final WoodlandTerrainQueries.Cache terrain = new WoodlandTerrainQueries.Cache();
        final EnclavePlacement enclave = new EnclavePlacement(ENCLAVE);

        public PlacementContext context(int x, int z) {

            return WoodlandPlacement.this.context(sampler, x, z);
        }

        public String host(int x, int z) {

            // Enclave support must use hosts before enclave replacement.
            return coherentHost(sampler, x, z);
        }

        public double noise(EnclaveDefinition.Noise field, int x, int z) {

            return WoodlandTerrainQueries.noise(switch (field) {
                case TEMPERATURE -> sampler.temperature();
                case HUMIDITY -> sampler.humidity();
            }, x, z);
        }

        final Map<Long, BiomeChoice> columns = new HashMap<>();
    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler sampler) {

        var c = local.get();
        if (c.sampler != sampler) {
            c.terrain.clear();
            c.columns.clear();
            Arrays.fill(c.hostValues, null);
            c.enclave.clear();
            c.sampler = sampler;
        }

        return c;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private Context context(Climate.Sampler sampler, int x, int z) {

        return WoodlandTerrainQueries.context(cache(sampler).terrain, sampler, x, z, coast.seaLevel, COMPETITION);
    }

    private String selectHost(Context context) {

        return HOSTS.select(context).runtimeBiome();
    }

    private String regionalHost(Climate.Sampler sampler, int x, int z) {

        if (!COMPETITION) {
            return selectHost(context(sampler, x, z));
        }

        var cache = cache(sampler);
        long key = key(x, z);
        int slot = (int) RegionalChoice.mix(key) & (HOST_CACHE_SIZE - 1);
        if (cache.hostValues[slot] != null && cache.hostKeys[slot] == key) {
            return cache.hostValues[slot];
        }

        String result = selectHost(context(sampler, x, z));
        cache.hostKeys[slot] = key;
        cache.hostValues[slot] = result;
        return result;
    }

    private String coherentHost(Climate.Sampler sampler, int x, int z) {

        String centre = regionalHost(sampler, x, z);
        var support = new LinkedHashMap<String, Integer>();
        support.put(centre, 1 << 4);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                String neighbour = regionalHost(sampler, x + dx * VOTE_SPACING, z + dz * VOTE_SPACING);
                int bit = 1 << ((dx + 1) * 3 + dz + 1);
                support.put(neighbour, support.getOrDefault(neighbour, 0) | bit);
            }
        }

        int centreMask = support.get(centre);
        int centreVotes = Integer.bitCount(centreMask);
        if (centreVotes >= 4 || NeighbourSupport.hasInterior(centreMask)) {
            return centre;
        }

        // Require a unique leader with area support, not just another thin strip.
        String winner = centre;
        int best = 0;
        int runnerUp = 0;
        for (var entry : support.entrySet()) {
            if (entry.getKey().equals(centre)) {
                continue;
            }

            int votes = Integer.bitCount(entry.getValue());
            if (votes > best) {
                runnerUp = best;
                best = votes;
                winner = entry.getKey();
            }
            else if (votes > runnerUp) {
                runnerUp = votes;
            }
        }

        if (best >= 3 && best >= centreVotes + 2 && best > runnerUp
            && NeighbourSupport.hasInterior(support.get(winner))
            && HOSTS.eligible(winner, context(sampler, x, z))) {
            return winner;
        }

        return centre;
    }

    /**
     * Refines eligible sources. The callback must return initial biome choices, before woodland refinement.
     */
    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, BiomeChoice original,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        if (!BIOMES.contains(original.biome())) {
            return original;
        }

        var cache = cache(sampler);
        long key = key(x, z);
        var saved = cache.columns.get(key);
        if (saved != null) {
            return saved;
        }

        String biome = coherentHost(sampler, x, z);
        var enclave = cache.enclave.select(biome, x, z, cache, originalAt);
        if (enclave != null) {
            biome = enclave.runtimeBiome();
        }

        String family = enclave != null ? enclave.family() : HOSTS.family(biome);
        if (family == null) {
            throw new IllegalStateException("Undefined woodland candidate: " + biome);
        }

        var result = new BiomeChoice(biome, family,
            "Regional woodland/open country with broad-slope suitability");
        if (cache.columns.size() >= COLUMN_CACHE_LIMIT) {
            cache.columns.clear();
        }

        cache.columns.put(key, result);
        return result;
    }
}
