package com.whichonespink.rtg.biome.placement.volcanic;

import java.util.Arrays;
import java.util.HashMap;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.upland.UplandPlacement;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Assigns volcanic summit and foothill biomes around qualifying mountain anchors. It changes biome ownership,
 * not mountain geometry. BiomePlacement checks eligible host families before invoking this refinement.
 *
 * <p>Weighted alternatives in the province catalogue enable the feature. A province choice other than stony
 * peaks permits anchor qualification, which also requires local height and UplandPlacement's volcanic-core
 * test. The selected province acts as a gate. Summit and foothill outputs are explicitly the Biomes O' Plenty
 * volcano and volcanic-plains biomes.
 *
 * <p>A bounded grid search supplies nearby anchors, then distance, height and mountain influence decide the
 * replacement. Anchor decisions and tile lists are cached per thread and sampler identity. The supplied upland
 * policy must stay consistent while cached results are reused. Each cache also clears at its own size limit.
 */
public final class VolcanicPlacement {

    public VolcanicPlacement(PlacementDefinitions definitions) {

        PROVINCES = definitions.definition("volcanic_provinces", PlacementCatalogue.class);
        ENABLED = PROVINCES.hasCompetition();
    }

    private final PlacementCatalogue PROVINCES;
    private final boolean ENABLED;

    private record Province(long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            throw new IllegalArgumentException("Volcanic province draw has no local signals: " + signal);
        }
    }

    private static final int GRID_SPACING = 128;
    private static final int SEARCH_RADIUS_TILES = 3;
    private static final int ANCHOR_CACHE_LIMIT = 8192;
    private static final int TILE_CACHE_LIMIT = 2048;
    private static final int MAX_ANCHORS = 64;
    private static final int MAX_DISTANCE = 384;
    private static final long[] EMPTY = new long[0];
    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private static final class Cache {

        Climate.Sampler sampler;
        final HashMap<Long, Boolean> anchors = new HashMap<>();
        final HashMap<Long, long[]> tiles = new HashMap<>();
    }

    public boolean eligible(BiomeChoice host) {

        return ENABLED && switch (host.family()) {
            case "M", "P", "L", "U", "D", "H" -> true;
            default -> false;
        };
    }

    private static long key(int x, int z) {

        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private boolean anchor(Cache cache, UplandPlacement uplands, int x, int z) {

        long position = key(x, z);
        Boolean known = cache.anchors.get(position);
        if (known != null) {
            return known;
        }

        var sampler = cache.sampler;
        long seed = 0;
        var routing = RiverRouting.find(sampler.weirdness());
        if (routing != null && routing.woodlands() != null) {
            seed = routing.woodlands().species().seed();
        }

        long province = RegionalChoice.key(seed, Math.floorDiv(x, 2), Math.floorDiv(z, 2), 0, 0);
        boolean owned = !PROVINCES.select(new Province(province)).runtimeBiome().equals("stony_peaks");
        if (owned) {
            var point = new DensityFunction.SinglePointContext(x, 128, z);
            owned = sampler.depth().compute(point) > 0.18 && uplands.volcanicCore(sampler, x, z);
        }

        if (cache.anchors.size() >= ANCHOR_CACHE_LIMIT) {
            cache.anchors.clear();
        }

        cache.anchors.put(position, owned);
        return owned;
    }

    private long[] nearby(Climate.Sampler sampler, UplandPlacement uplands, int x, int z) {

        var cache = local.get();
        if (cache.sampler != sampler) {
            cache.tiles.clear();
            cache.anchors.clear();
            cache.sampler = sampler;
        }

        int tileX = Math.floorDiv(x, GRID_SPACING);
        int tileZ = Math.floorDiv(z, GRID_SPACING);
        long tile = key(tileX, tileZ);
        var known = cache.tiles.get(tile);
        if (known != null) {
            return known;
        }

        long[] candidates = EMPTY;
        int count = 0;

        // Include the far edge of the tile as well as the surrounding grid sites.
        for (int dx = -SEARCH_RADIUS_TILES; dx <= SEARCH_RADIUS_TILES + 1; dx++) {
            for (int dz = -SEARCH_RADIUS_TILES; dz <= SEARCH_RADIUS_TILES + 1; dz++) {
                int anchorX = (tileX + dx) * GRID_SPACING;
                int anchorZ = (tileZ + dz) * GRID_SPACING;
                if (anchor(cache, uplands, anchorX, anchorZ)) {
                    if (count == 0) {
                        candidates = new long[MAX_ANCHORS];
                    }

                    candidates[count++] = key(anchorX, anchorZ);
                }
            }
        }

        if (count > 0) {
            candidates = Arrays.copyOf(candidates, count);
        }

        if (cache.tiles.size() >= TILE_CACHE_LIMIT) {
            cache.tiles.clear();
        }

        cache.tiles.put(tile, candidates);
        return candidates;
    }

    public BiomeChoice apply(Climate.Sampler sampler, UplandPlacement uplands, int x, int z,
                             TerrainSignals climate, double height, BiomeChoice host) {

        int nearestDistanceSquared = Integer.MAX_VALUE;
        for (long anchor : nearby(sampler, uplands, x, z)) {
            int dx = x - (int) (anchor >> 32);
            int dz = z - (int) anchor;
            nearestDistanceSquared = Math.min(nearestDistanceSquared, dx * dx + dz * dz);
        }

        if (nearestDistanceSquared > MAX_DISTANCE * MAX_DISTANCE) {
            return host;
        }

        double distance = Math.sqrt(nearestDistanceSquared);
        double mountainInfluence = TerrainMasks.mask("mountains", climate);

        // The foot climbs with distance from the core, keeping a low saddle outside the upper face.
        if (height >= 94 + distance * 0.21 && distance < 240 + 144 * mountainInfluence) {
            return new BiomeChoice("biomesoplenty:volcano", "M", "Volcanic summit and supporting faces");
        }

        double foothillRadius = 255 + 72 * climate.h() + 50 * mountainInfluence;
        if (height >= 64 && height < 134 && distance < foothillRadius) {
            return new BiomeChoice("biomesoplenty:volcanic_plains", "L", "Foot of a volcanic mountain");
        }

        return host;
    }
}
