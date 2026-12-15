package com.whichonespink.rtg.biome.placement.maritime;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Chooses one regional biome for connected samples of the offshore island uplift footprint. It starts from
 * the nearest active corner of a 64-block grid cell and follows cardinal connections between active sites.
 * The footprint can join exposed lobes without checking the actual coastline or generated blocks.
 *
 * <p>A completed component uses its mean position for temperature and a seeded anchor hash for catalogue
 * competition. Traversal stops early if it reaches a cached owner. No active corner, or a search exceeding
 * the component budget, falls back to mushroom fields. The chosen owner is saved for every discovered site.
 *
 * <p>Site and owner maps are thread-local and reset when sampler identity changes. Each map also clears at
 * its own capacity boundary. Component limits, traversal order and cached-owner reuse are part of this bounded
 * selection algorithm, so it isn't an unrestricted connected-component search.
 */
final class IslandPlacement {

    private static final int GRID = 64;
    private static final int COMPONENT_LIMIT = 512;
    private static final int SITE_CACHE_LIMIT = 8192;
    private static final int OWNER_CACHE_LIMIT = 8192;
    private static final String DEFAULT_BIOME = "mushroom_fields";
    private static final int[][] DIRECTIONS = {{0, GRID}, {0, -GRID}, {GRID, 0}, {-GRID, 0}};
    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);
    private final PlacementCatalogue catalogue;

    IslandPlacement(PlacementCatalogue catalogue) {

        this.catalogue = catalogue;
    }

    private record Context(double temperature, double humidity, long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                default -> throw new IllegalArgumentException("Unavailable maritime signal: " + signal);
            };
        }
    }

    private static final class Cache {

        Climate.Sampler sampler;
        final Map<Long, String> owners = new HashMap<>();
        final Map<Long, Boolean> sites = new HashMap<>();
    }

    private static long seed(Climate.Sampler sampler) {

        var routing = RiverRouting.find(sampler.weirdness());
        if (routing != null && routing.woodlands() != null) {
            return routing.woodlands().species().seed();
        }

        return 0;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static boolean site(Cache cache, int x, int z) {

        long key = key(x, z);
        Boolean saved = cache.sites.get(key);
        if (saved != null) {
            return saved;
        }

        var point = new DensityFunction.SinglePointContext(x, 128, z);
        var sampler = cache.sampler;
        var signals = new TerrainSignals(sampler.continentalness().compute(point), sampler.erosion().compute(point),
            0, 0, sampler.weirdness().compute(point));

        // The broader uplift footprint joins exposed lobes of the same landform.
        boolean active = TerrainMasks.mask("islands", signals) > .45;
        if (cache.sites.size() >= SITE_CACHE_LIMIT) {
            cache.sites.clear();
        }

        cache.sites.put(key, active);
        return active;
    }

    String biome(Climate.Sampler sampler, int x, int z) {

        var cache = local.get();
        if (cache.sampler != sampler) {
            cache.owners.clear();
            cache.sites.clear();
            cache.sampler = sampler;
        }

        int gridX = Math.floorDiv(x, GRID) * GRID;
        int gridZ = Math.floorDiv(z, GRID) * GRID;
        long nearest = 0;
        int nearestDistanceSquared = Integer.MAX_VALUE;
        for (int dx = 0; dx <= GRID; dx += GRID) {
            for (int dz = 0; dz <= GRID; dz += GRID) {
                int siteX = gridX + dx;
                int siteZ = gridZ + dz;
                int distanceSquared = (siteX - x) * (siteX - x) + (siteZ - z) * (siteZ - z);

                // Equal distances retain the first active corner.
                if (distanceSquared < nearestDistanceSquared && site(cache, siteX, siteZ)) {
                    nearest = key(siteX, siteZ);
                    nearestDistanceSquared = distanceSquared;
                }
            }
        }

        if (nearestDistanceSquared == Integer.MAX_VALUE) {
            return DEFAULT_BIOME;
        }

        String known = cache.owners.get(nearest);
        if (known != null) {
            return known;
        }

        return resolveOwner(cache, nearest);
    }

    private String resolveOwner(Cache cache, long start) {

        Set<Long> visited = new HashSet<>();
        var queue = new ArrayDeque<Long>();
        visited.add(start);
        queue.add(start);
        String owner = null;
        long sumX = 0;
        long sumZ = 0;
        long anchor = start;
        while (!queue.isEmpty() && owner == null) {
            long current = queue.removeFirst();
            owner = cache.owners.get(current);
            if (owner != null) {
                break;
            }

            int x = (int) (current >> 32);
            int z = (int) current;
            sumX += x;
            sumZ += z;
            anchor = Math.min(anchor, current);
            for (int[] offset : DIRECTIONS) {
                long next = key(x + offset[0], z + offset[1]);
                if (site(cache, x + offset[0], z + offset[1]) && visited.add(next)) {
                    queue.addLast(next);
                }
            }

            if (visited.size() > COMPONENT_LIMIT) {
                owner = DEFAULT_BIOME;
            }
        }

        if (owner == null) {
            var point = new DensityFunction.SinglePointContext((int) (sumX / visited.size()), 128,
                (int) (sumZ / visited.size()));
            double temperature = cache.sampler.temperature().compute(point);
            long region = RegionalChoice.mix(seed(cache.sampler) ^ anchor);
            owner = catalogue.select(new Context(temperature, 0, region)).runtimeBiome();
        }

        if (cache.owners.size() + visited.size() > OWNER_CACHE_LIMIT) {
            cache.owners.clear();
        }

        // Discovered sites include queued nodes when traversal joins a known owner.
        for (long position : visited) {
            cache.owners.put(position, owner);
        }

        return owner;
    }
}
