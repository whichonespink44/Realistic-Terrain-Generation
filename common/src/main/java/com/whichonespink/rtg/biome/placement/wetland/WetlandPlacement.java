package com.whichonespink.rtg.biome.placement.wetland;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementEligibility;
import com.whichonespink.rtg.biome.placement.wetland.WetlandTerrainQueries.Context;

/**
 * Decides whether an initial biome can become a wetland, then delegates its biome variant to WetlandVariants.
 * Definitions identify existing wetland sources, eligible expansion land, site suitability and required
 * surrounding support. Horizontal coordinates are block coordinates.
 *
 * <p>A suitable centre still needs support from a three-by-three neighbourhood of initial biome choices.
 * These probes count eligible land, suitable sites, tropical participants and the extent of existing wetland
 * cores. A rejected site returns null so BiomePlacement can continue through its non-wetland selection path.
 *
 * <p>Each instance owns thread-local regional and column caches that clear when sampler identity changes.
 * Column entries retain both accepted and rejected decisions and are reused only for an equal original choice.
 * The initial-biome callback must remain consistent while cached results are reused. Optional traces record
 * support decisions when they're evaluated.
 */
public final class WetlandPlacement {

    private static final int COLUMN_CACHE_LIMIT = 8192;
    private static final int SUPPORT_SPACING = 64;

    private final Set<String> tropicalSources;

    public final Set<String> BIOMES;
    public final Set<String> LAND;

    public boolean eligible(String biome) {

        return BIOMES.contains(biome) || LAND.contains(biome);
    }

    private final WetlandVariants variants;
    private final boolean COMPETITION;
    private final PlacementEligibility SUITABILITY;
    private final PlacementEligibility VARIANT_ELIGIBILITY;
    private final PlacementEligibility SUPPORT;

    /**
     * Caches height and regional context within one suitability check. Local climate is read whenever requested.
     */
    private final class SuitabilityContext implements PlacementContext, DensityFunction.FunctionContext {

        final Climate.Sampler sampler;
        final int x;
        final int z;
        boolean heightRead;
        double localHeight;
        Context regional;

        SuitabilityContext(Climate.Sampler sampler, int x, int z) {

            this.sampler = sampler;
            this.x = x;
            this.z = z;
        }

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

            switch (signal) {
                case LOCAL_HEIGHT:
                    if (!heightRead) {
                        localHeight = 128 + 128 * sampler.depth().compute(this);
                        heightRead = true;
                    }

                    return localHeight;
                case LOCAL_TEMPERATURE:
                    return sampler.temperature().compute(this);
                case LOCAL_HUMIDITY:
                    return sampler.humidity().compute(this);
                default:
                    if (regional == null) {
                        regional = context(sampler, x, z);
                    }

                    return regional.value(signal);
            }
        }
    }

    private record SupportContext(int support, int participants, int tropical,
                                  int wetlandCore, int coreSpan) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case SUPPORT_COUNT -> support;
                case PARTICIPANT_COUNT -> participants;
                case TROPICAL_SUPPORT -> tropical;
                case WETLAND_SUPPORT -> wetlandCore;
                case WETLAND_CORE_SPAN -> coreSpan;
                default ->
                    throw new IllegalArgumentException("Signal unavailable in wetland support context: " + signal);
            };
        }
    }

    // A saved entry also records rejected (null) results.
    private record Saved(BiomeChoice original, BiomeChoice result) {

    }

    private static final class Cache {

        Climate.Sampler sampler;
        final WetlandTerrainQueries.Cache terrain = new WetlandTerrainQueries.Cache();
        final Map<Long, Saved> columns = new HashMap<>();
    }

    private final PlacementTrace trace;

    public WetlandPlacement() {

        this(null);
    }

    public WetlandPlacement(PlacementTrace trace) {

        this(PlacementDefinitions.baseline(), trace);
    }

    public WetlandPlacement(PlacementDefinitions definitions, PlacementTrace trace) {

        this.trace = trace;
        BIOMES = definitions.definition("biome_relationships", BiomeRelationships.class).group("wetland_sources");
        LAND = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "wetland_expansion_sources");
        var hosts = definitions.definition("wetland_hosts", PlacementCatalogue.class);
        COMPETITION = hosts.hasCompetition();
        SUITABILITY = definitions.definition("wetland_suitability", PlacementEligibility.class);
        VARIANT_ELIGIBILITY = definitions.definition("wetland_variant_support", PlacementEligibility.class);
        SUPPORT = definitions.definition("wetland_support", PlacementEligibility.class);
        tropicalSources = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "tropical_sources");
        variants = new WetlandVariants(hosts, COMPETITION, trace);
    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler sampler) {

        var c = local.get();
        if (c.sampler != sampler) {
            c.terrain.clear();
            c.columns.clear();
            c.sampler = sampler;
        }

        return c;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    public static double height(Climate.Sampler sampler, int x, int z) {

        return WetlandTerrainQueries.height(sampler, x, z);
    }

    private Context context(Climate.Sampler sampler, int x, int z) {

        return WetlandTerrainQueries.context(cache(sampler).terrain, sampler, x, z);
    }

    /**
     * Suitability alone is insufficient: apply also requires neighbouring eligible lowland.
     */
    public boolean suitable(Climate.Sampler sampler, int x, int z) {

        return SUITABILITY.matches(new SuitabilityContext(sampler, x, z));
    }

    /**
     * Null leaves the caller to select non-wetland terrain. Neighbours use initial biome choices.
     */
    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, BiomeChoice original,
                             BiFunction<Integer, Integer, BiomeChoice> originalAt) {

        if (!eligible(original.biome())) {
            return null;
        }

        var cache = cache(sampler);
        long k = key(x, z);
        var saved = cache.columns.get(k);
        if (saved != null && saved.original.equals(original)) {
            return saved.result;
        }

        BiomeChoice result = null;
        if (suitable(sampler, x, z)) {
            int support = 0;
            int variantSupport = 0;
            int participants = 0;
            int tropical = 0;
            int wetlandCore = 0;
            int minCoreX = 2;
            int maxCoreX = -2;
            int minCoreZ = 2;
            int maxCoreZ = -2;
            Context[] supportedContexts = null;
            if (COMPETITION) {
                supportedContexts = new Context[9];
            }

            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int xx = x + dx * SUPPORT_SPACING;
                    int zz = z + dz * SUPPORT_SPACING;
                    String biome = originalAt.apply(xx, zz).biome();
                    boolean land = eligible(biome);
                    if (tropicalSources.contains(biome)) {
                        tropical++;
                    }

                    if (land) {
                        participants++;
                    }

                    if (land && suitable(sampler, xx, zz)) {
                        support++;
                        if (BIOMES.contains(biome)) {
                            wetlandCore++;
                            minCoreX = Math.min(minCoreX, dx);
                            maxCoreX = Math.max(maxCoreX, dx);
                            minCoreZ = Math.min(minCoreZ, dz);
                            maxCoreZ = Math.max(maxCoreZ, dz);
                        }

                        var c = context(sampler, xx, zz);
                        if (VARIANT_ELIGIBILITY.matches(c)) {
                            variantSupport++;
                        }

                        if (supportedContexts != null) {
                            supportedContexts[(dx + 1) * 3 + dz + 1] = c;
                        }
                    }
                }
            }

            // Keep support counts separate so the definition can distinguish wetland cores from expansion land.
            int coreSpan = Math.max(0, Math.max(maxCoreX - minCoreX, maxCoreZ - minCoreZ));
            boolean supported = SUPPORT.matches(new SupportContext(support, participants, tropical, wetlandCore,
                coreSpan));
            if (trace != null && trace.at(x, z)) {
                trace.add("wetland_support", "participants", participants, "support", support, "mangrove_support",
                    variantSupport, "tropical_participants", tropical, "wetland_core", wetlandCore, "core_span", coreSpan,
                    "accepted", supported);
            }

            if (supported) {
                var c = context(sampler, x, z);
                var selected = variants.select(sampler, x, z, c, variantSupport);
                if (supportedContexts != null) {
                    selected = variants.coherentVariant(sampler, x, z, variantSupport, supportedContexts, selected);
                }

                result = new BiomeChoice(selected.runtimeBiome(), selected.family(),
                    "Supported humid gentle lowland wetland");
            }
        }

        if (cache.columns.size() >= COLUMN_CACHE_LIMIT) {
            cache.columns.clear();
        }

        cache.columns.put(k, new Saved(original, result));
        return result;
    }
}
