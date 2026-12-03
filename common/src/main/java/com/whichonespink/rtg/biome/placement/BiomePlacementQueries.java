package com.whichonespink.rtg.biome.placement;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.maritime.ShoreConnection;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Supplies the geographic probes used by BiomePlacement to recognise shores, enclosed wetlands, inland
 * channels and open riverbanks. Probes use terrain signals and estimated heights, not generated blocks.
 * All horizontal coordinates are block coordinates.
 *
 * <p>Each instance owns a cache per worker thread. Switching sampler identity clears every map. Point entries
 * are evicted in insertion order, while each decision map clears when it reaches its limit.
 *
 * <p>Keys contain only horizontal coordinates. Supplied heights must describe the same terrain, and bank
 * selection callbacks and arid settings must stay consistent while cached results are reused.
 */
final class BiomePlacementQueries {

    @FunctionalInterface
    interface BankSelection {

        BiomeChoice choose(Climate.Sampler sampler, int x, int y, int z, boolean arid);
    }

    private static final int POINT_CACHE_LIMIT = 8192;
    private static final int DECISION_CACHE_LIMIT = 8192;

    private final InitialBiomeSelection initial;

    BiomePlacementQueries(InitialBiomeSelection initial) {

        this.initial = initial;
    }

    record Point(double height, boolean marine, boolean shoreLand, boolean channel, boolean wetland,
                 boolean wetlandMargin, TerrainSignals signals) {

    }

    record Shore(boolean coastal, boolean steep) {

    }

    private static final class Cache {

        Climate.Sampler sampler;

        // Primitive keys avoid boxing on every probe. Point reads leave insertion order intact.
        final Long2ObjectLinkedOpenHashMap<Point> points = new Long2ObjectLinkedOpenHashMap<>();
        final Long2ObjectOpenHashMap<Shore> shores = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Boolean> openBanks = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Boolean> wetlandPockets = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Boolean> inlandChannels = new Long2ObjectOpenHashMap<>();
    }

    private final ThreadLocal<Cache> local = ThreadLocal.withInitial(Cache::new);

    private Cache cache(Climate.Sampler sampler) {

        var cache = local.get();
        if (cache.sampler != sampler) {
            cache.points.clear();
            cache.shores.clear();
            cache.inlandChannels.clear();
            cache.wetlandPockets.clear();
            cache.openBanks.clear();
            cache.sampler = sampler;
        }

        return cache;
    }

    double surfaceHeight(Climate.Sampler sampler, int x, int z) {

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var saved = cache(sampler).points.get(key);
        if (saved != null) {
            return saved.height();
        }

        // A descending face probe needs height, not a new climate classification.
        return TerrainQueryCache.height(sampler, x, z);
    }

    Point point(Climate.Sampler sampler, int x, int z) {

        var cache = cache(sampler);
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var found = cache.points.get(key);
        if (found != null) {
            return found;
        }

        var s = TerrainSignals.sample(sampler, x, z);
        double height = TerrainQueryCache.height(sampler, x, z);

        // Use the actual pre-refinement biome classification, not a second marine formula.
        var classified = initial.classifySurfaceForProbe(s, height);
        boolean marine = classified.family().equals("O") || classified.family().equals("S");
        boolean channel = classified.family().equals("R") && TerrainMasks.mask("rivers", s) > .7;
        boolean margin = marine && initial.COAST.shallowFreshwaterShelf(height, s.c())
            && initial.COAST.hasWetlandInfluence(TerrainMasks.mask("wetlands", s));
        var result = new Point(height, marine, classified.family().equals("C"), channel,
            classified.family().equals("W"), margin, s);
        if (cache.points.size() >= POINT_CACHE_LIMIT) {
            cache.points.removeFirst();
        }

        cache.points.put(key, result);
        return result;
    }

    private int channelVotes(Climate.Sampler sampler, int x, int z, int radius, int maxMarine) {

        int channels = 0;
        int marine = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                Point neighbour = point(sampler, x + dx * radius, z + dz * radius);
                if (neighbour.marine()) {
                    marine++;
                }

                if (marine > maxMarine) {
                    return -1;
                }

                if (neighbour.channel()) {
                    channels++;
                }
            }
        }

        return channels;
    }

    private boolean hasChannelContinuity(Climate.Sampler sampler, int x, int z) {

        int outer = channelVotes(sampler, x, z, 64, 1);
        if (outer < 0) {
            return false;
        }

        int middle = channelVotes(sampler, x, z, 32, 2);
        if (middle < 1) {
            return false;
        }

        if (middle >= 2 && outer >= 1) {
            return true;
        }

        // A bend can pass between the outer probes. Require channel evidence on both inner rings.
        int inner = channelVotes(sampler, x, z, 16, 3);
        return inner >= 2 || (inner == 1 && middle >= 2);
    }

    boolean inlandChannel(Climate.Sampler sampler, int x, int z) {

        Point centre = point(sampler, x, z);
        if (centre.signals().c() <= initial.COAST.freshwaterContinentalness) {
            return false;
        }

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var decisions = cache(sampler).inlandChannels;
        Boolean saved = decisions.get(key);
        if (saved != null) {
            return saved;
        }

        // A local channel must continue into predominantly non-marine surroundings.
        boolean result = hasChannelContinuity(sampler, x, z);
        if (decisions.size() >= DECISION_CACHE_LIMIT) {
            decisions.clear();
        }

        decisions.put(key, Boolean.valueOf(result));
        return result;
    }

    // The supplied centre belongs to these coordinates and this sampler.
    boolean enclosedWetland(Climate.Sampler sampler, int x, int z, Point centre) {

        if (!centre.wetlandMargin()) {
            return false;
        }

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var decisions = cache(sampler).wetlandPockets;
        Boolean saved = decisions.get(key);
        if (saved != null) {
            return saved;
        }

        boolean enclosed = wetlandSurrounds(sampler, x, z) && !inlandChannel(sampler, x, z);
        if (decisions.size() >= DECISION_CACHE_LIMIT) {
            decisions.clear();
        }

        decisions.put(key, Boolean.valueOf(enclosed));
        return enclosed;
    }

    private boolean wetlandSurrounds(Climate.Sampler sampler, int x, int z) {

        int wetlandVotes = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                Point outer = point(sampler, x + dx * 64, z + dz * 64);
                if (outer.marine()) {
                    return false;
                }

                if (outer.wetland()) {
                    wetlandVotes++;
                }
            }
        }

        if (wetlandVotes == 0) {
            return false;
        }

        int nearMarine = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                Point inner = point(sampler, x + dx * 32, z + dz * 32);
                if (inner.marine()) {
                    nearMarine++;
                    if (nearMarine > 1) {
                        return false;
                    }
                }

                if (inner.wetland()) {
                    wetlandVotes++;
                }
            }
        }

        return wetlandVotes >= 2;
    }

    // Height comes from this sampler. Arid mode and bank selection stay fixed for its cached decisions.
    boolean openBank(Climate.Sampler sampler, int x, int z, double height, boolean arid,
                     BankSelection selection) {

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var decisions = cache(sampler).openBanks;
        Boolean open = decisions.get(key);
        if (open == null) {
            open = facesOpenBank(sampler, x, z, height, arid, selection);
            if (decisions.size() >= DECISION_CACHE_LIMIT) {
                decisions.clear();
            }

            decisions.put(key, open);
        }

        return open;
    }

    private boolean facesOpenBank(Climate.Sampler sampler, int x, int z, double height, boolean arid,
                                  BankSelection selection) {

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                int step = dx != 0 && dz != 0 ? 12 : 16;
                int sx = dx * step;
                int sz = dz * step;
                if (!point(sampler, x + sx, z + sz).channel() && !point(sampler, x + 2 * sx, z + 2 * sz).channel()) {
                    continue;
                }

                if (point(sampler, x - 3 * sx, z - 3 * sz).height() < height + 48) {
                    continue;
                }

                int farX = x + 3 * sx;
                int farZ = z + 3 * sz;
                Point far = point(sampler, farX, farZ);
                if (far.height() < initial.COAST.seaLevel || far.height() > 95) {
                    continue;
                }

                var bank = selection.choose(sampler, farX, 320, farZ, arid);
                if (bank.biome().equals("plains")) {
                    return true;
                }
            }
        }

        return false;
    }

    Shore shore(Climate.Sampler sampler, int x, int z, double height) {

        var cache = cache(sampler);
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var saved = cache.shores.get(key);
        if (saved != null) {
            return saved;
        }

        boolean coast = false, steep = false;
        if (initial.COAST.shoreHeight(height)) {
            coast = ShoreConnection.connected((dx, dz) -> {
                var p = point(sampler, x + dx, z + dz);
                if (p.marine() && !enclosedWetland(sampler, x + dx, z + dz, p)) {
                    return p.height() <= initial.COAST.seaLevel - 1 ? ShoreConnection.OCEAN : ShoreConnection.SHALLOW_WATER;
                }

                return p.shoreLand() ? ShoreConnection.SHORE : ShoreConnection.BLOCKED;
            }, (dx, dz) -> initial.mayBeMarine(
                sampler.continentalness().compute(new DensityFunction.SinglePointContext(x + dx, 128, z + dz))));
            if (coast) {
                double east = point(sampler, x + 8, z).height(), west = point(sampler, x - 8, z).height();
                double north = point(sampler, x, z - 8).height(), south = point(sampler, x, z + 8).height();
                steep = Math.hypot(east - west, south - north) / 16 > initial.COAST.steepSlope;
            }
        }

        if (cache.shores.size() >= DECISION_CACHE_LIMIT) {
            cache.shores.clear();
        }

        var result = new Shore(coast, steep);
        cache.shores.put(key, result);
        return result;
    }
}
