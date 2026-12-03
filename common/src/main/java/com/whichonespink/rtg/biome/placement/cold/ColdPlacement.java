package com.whichonespink.rtg.biome.placement.cold;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.cold.ColdTerrainQueries.Context;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementEligibility;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.ProfileSignals;

import static com.whichonespink.rtg.biome.placement.cold.ColdTerrainQueries.height;
import static com.whichonespink.rtg.biome.placement.cold.ColdTerrainQueries.lerp;
import static com.whichonespink.rtg.biome.placement.cold.ColdTerrainQueries.noise;

/**
 * Applies cold-region refinements to eligible biome choices from the preceding placement stages.
 * Relationship definitions provide mild/frozen pairs, steep-lowland replacements and the ice-enclave fallback.
 * Freezing selects a biome variant here. It doesn't place ice or snow blocks.
 *
 * <p>Biomes with a freezing pair use the configured freezing conditions. Other eligible biomes are checked
 * for steep terrain, then for unsupported ice enclaves. Ice support measures suitable terrain sites, while
 * snowy support counts hosts from the preceding placement stage. Freshwater hosts use the freezing test
 * when contributing to snowy support, avoiding a recursive call to final cold placement.
 *
 * <p>Each instance owns thread-local terrain and support caches, all cleared when sampler identity changes.
 * Support maps also clear independently at their limits. Their keys contain only horizontal block coordinates,
 * so the supplied host callback must remain consistent while cached snowy support is reused. Final biome
 * choices aren't cached by this class.
 */
public final class ColdPlacement {

    private static final int SUPPORT_GRID = 128;
    private static final int SUPPORT_CACHE_LIMIT = 2048;
    private static final int ICE_SITE_SPACING = 96;
    private static final int SNOWY_HOST_SPACING = 160;

    public ColdPlacement() {

        this(PlacementDefinitions.baseline());
    }

    public ColdPlacement(PlacementDefinitions definitions) {

        relationships = definitions.definition("biome_relationships", BiomeRelationships.class);
        RIVER_HOSTS = definitions.definition("biome_relationships", BiomeRelationships.class).group("cold_river_hosts");
        ICE_ENCLAVE = definitions.definition("biome_relationships", BiomeRelationships.class).role("ice_enclave");
        STEEP_FALLBACK = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "cold_steep_lowland");
        ENCLAVE_FALLBACK = definitions.definition("biome_relationships", BiomeRelationships.class).replacement(
            "cold_enclave_fallback");
        ELIGIBLE = definitions.definition("biome_relationships", BiomeRelationships.class).group("cold_sources");
        SNOWY_HOSTS = definitions.definition("biome_relationships", BiomeRelationships.class).group("snowy_hosts");
        FREEZING = definitions.definition("cold_freezing", PlacementEligibility.class);
        ICE_SITE = definitions.definition("cold_ice_site", PlacementEligibility.class);
        STEEP = definitions.definition("cold_steep_lowland", PlacementEligibility.class);
        ICE_REJECTION = definitions.definition("cold_ice_rejection", PlacementEligibility.class);
    }

    private final BiomeRelationships relationships;
    private final Set<String> RIVER_HOSTS;
    private final String ICE_ENCLAVE;
    private final PlacementCandidate STEEP_FALLBACK;
    private final PlacementCandidate ENCLAVE_FALLBACK;
    public final Set<String> ELIGIBLE;
    private final Set<String> SNOWY_HOSTS;
    private final PlacementEligibility FREEZING;
    private final PlacementEligibility ICE_SITE;
    private final PlacementEligibility STEEP;
    private final PlacementEligibility ICE_REJECTION;

    private static final class Cache {

        Climate.Sampler sampler;
        final ColdTerrainQueries.Cache terrain = new ColdTerrainQueries.Cache();
        final Map<Long, Double> ice = new HashMap<>();
        final Map<Long, Double> snowy = new HashMap<>();
    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler sampler) {

        var cache = local.get();
        if (cache.sampler != sampler) {
            cache.terrain.clear();
            cache.ice.clear();
            cache.snowy.clear();
            cache.sampler = sampler;
        }

        return cache;
    }

    private Context node(Climate.Sampler sampler, int x, int z) {

        return ColdTerrainQueries.node(cache(sampler).terrain, sampler, x, z);
    }

    private Context context(Climate.Sampler sampler, int x, int z) {

        return ColdTerrainQueries.context(cache(sampler).terrain, sampler, x, z);
    }

    private double iceNode(Climate.Sampler sampler, int x, int z) {

        // Refresh the terrain node and sampler-bound caches before checking for a saved support value.
        node(sampler, x, z);
        var cache = local.get();
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var saved = cache.ice.get(key);
        if (saved != null) {
            return saved;
        }

        double ice = 0;
        if (!(sampler.weirdness() instanceof RiverRouting routing) || routing.woodlands() == null) {
            throw new IllegalStateException("Missing seeded cold-region fields");
        }

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int siteX = x + dx * ICE_SITE_SPACING;
                int siteZ = z + dz * ICE_SITE_SPACING;
                double gradient = Math.hypot(height(sampler, siteX + 64, siteZ) - height(sampler, siteX - 64, siteZ),
                    height(sampler, siteX, siteZ + 64) - height(sampler, siteX, siteZ - 64)) / 128;
                PlacementContext site = signal -> switch (signal) {
                    case SLOPE -> gradient;
                    case LOCAL_HEIGHT -> height(sampler, siteX, siteZ);
                    case COLD_REGION_MEMBERSHIP ->
                        InitialBiomeSelection.coldRegion(noise(sampler.temperature(), siteX, siteZ)) ? 1 : 0;
                    case OPENNESS -> noise(routing.woodlands().openness(), siteX + 17011, siteZ - 9317);
                    case MATURITY -> noise(routing.woodlands().maturity(), siteX + 37019, siteZ + 27011);
                    default -> throw new IllegalArgumentException("Unavailable ice-site signal: " + signal);
                };
                if (ICE_SITE.matches(site)) {
                    ice++;
                }
            }
        }

        if (cache.ice.size() >= SUPPORT_CACHE_LIMIT) {
            cache.ice.clear();
        }

        cache.ice.put(key, ice / 9);
        return ice / 9;
    }

    private double iceSupport(Climate.Sampler sampler, int x, int z) {

        int gridX = Math.floorDiv(x, SUPPORT_GRID) * SUPPORT_GRID;
        int gridZ = Math.floorDiv(z, SUPPORT_GRID) * SUPPORT_GRID;
        double blendX = ProfileSignals.smooth(0, SUPPORT_GRID, x - gridX);
        double blendZ = ProfileSignals.smooth(0, SUPPORT_GRID, z - gridZ);
        return lerp(lerp(iceNode(sampler, gridX, gridZ), iceNode(sampler, gridX + SUPPORT_GRID, gridZ), blendX),
            lerp(iceNode(sampler, gridX, gridZ + SUPPORT_GRID),
                iceNode(sampler, gridX + SUPPORT_GRID, gridZ + SUPPORT_GRID), blendX), blendZ);
    }

    // Inspect the preceding placement stage only: never recurse into final cold placement.
    private double snowyNode(Climate.Sampler sampler, int x, int z,
                             BiFunction<Integer, Integer, BiomeChoice> host) {

        node(sampler, x, z);
        var cache = local.get();
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var saved = cache.snowy.get(key);
        if (saved != null) {
            return saved;
        }

        int support = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int neighbourX = x + dx * SNOWY_HOST_SPACING;
                int neighbourZ = z + dz * SNOWY_HOST_SPACING;
                String biome = host.apply(neighbourX, neighbourZ).biome();
                boolean snowy = SNOWY_HOSTS.contains(biome);

                // Configured freshwater hosts contribute only where the freezing conditions pass.
                if (RIVER_HOSTS.contains(biome)) {
                    snowy = frozen(sampler, neighbourX, neighbourZ);
                }

                if (snowy) {
                    support++;
                }
            }
        }

        double result = support / 9.0;
        if (cache.snowy.size() >= SUPPORT_CACHE_LIMIT) {
            cache.snowy.clear();
        }

        cache.snowy.put(key, result);
        return result;
    }

    public double snowySupport(Climate.Sampler sampler, int x, int z,
                               BiFunction<Integer, Integer, BiomeChoice> host) {

        int gridX = Math.floorDiv(x, SUPPORT_GRID) * SUPPORT_GRID;
        int gridZ = Math.floorDiv(z, SUPPORT_GRID) * SUPPORT_GRID;
        double blendX = ProfileSignals.smooth(0, SUPPORT_GRID, x - gridX);
        double blendZ = ProfileSignals.smooth(0, SUPPORT_GRID, z - gridZ);
        return lerp(lerp(snowyNode(sampler, gridX, gridZ, host),
                snowyNode(sampler, gridX + SUPPORT_GRID, gridZ, host), blendX),
            lerp(snowyNode(sampler, gridX, gridZ + SUPPORT_GRID, host),
                snowyNode(sampler, gridX + SUPPORT_GRID, gridZ + SUPPORT_GRID, host), blendX), blendZ);
    }

    /**
     * Tests biome-freezing conditions. Local temperature is sampled only if a condition requests it.
     */
    public boolean frozen(Climate.Sampler sampler, int x, int z) {

        var regional = context(sampler, x, z);
        return FREEZING.matches(signal -> {
            if (signal == PlacementContext.Signal.LOCAL_TEMPERATURE) {
                return noise(sampler.temperature(), x, z);
            }

            return regional.value(signal);
        });
    }

    /**
     * Refines the preceding choice. The host callback must stop before this cold-placement stage.
     */
    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, BiomeChoice before,
                             BiFunction<Integer, Integer, BiomeChoice> host) {

        String biome = before.biome();
        if (!ELIGIBLE.contains(biome)) {
            return before;
        }

        String next = biome;
        String family = before.family();
        var pair = relationships.freezing(biome);
        if (pair != null) {
            next = frozen(sampler, x, z) ? pair.frozen() : pair.mild();
        }
        else {
            var regional = context(sampler, x, z);
            if (STEEP.matches(regional)) {
                next = STEEP_FALLBACK.runtimeBiome();
                family = STEEP_FALLBACK.family();
            }
            else if (biome.equals(ICE_ENCLAVE) && ICE_REJECTION.matches(signal -> switch (signal) {
                case ICE_SUPPORT -> iceSupport(sampler, x, z);
                case SNOWY_SUPPORT -> snowySupport(sampler, x, z, host);
                default -> regional.value(signal);
            })) {
                next = ENCLAVE_FALLBACK.runtimeBiome();
            }
        }

        if (next.equals(biome)) {
            return before;
        }

        return new BiomeChoice(next, family, "Regional cold-land continuity and supported freezing");
    }
}
