package com.whichonespink.rtg.region;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Independent per-biome territories with weighted owners and continuous, core-preserving mixtures.
 */
public final class BiomeRegions {

    public static final int MAX_VARIANTS = 64;
    private static final long X_SALT = 0x9e3779b97f4a7c15L;
    private static final long Z_SALT = 0xc2b2ae3d27d4eb4fL;
    private static final long POSITION_SALT = 0x524547494f4eL;
    private static final long OWNER_SALT = 0x4445434f52415445L;
    private final long seed;
    private final RegionGeometry geometry;
    private final List<RegionVariant> variants;
    private final double totalWeight;

    public BiomeRegions(long worldSeed, String biome, RegionGeometry geometry, List<RegionVariant> variants) {

        if (biome == null || !biome.matches("[a-z0-9_.-]+:[a-z0-9/._-]+") || geometry == null) {
            throw new IllegalArgumentException("A biome ID and region geometry are required");
        }

        if (variants == null || variants.isEmpty() || variants.size() > MAX_VARIANTS) {
            throw new IllegalArgumentException("Expected 1 to " + MAX_VARIANTS + " variants");
        }

        var enabled = new ArrayList<RegionVariant>();
        var ids = new HashSet<String>();
        for (RegionVariant variant : variants) {
            if (variant == null || !ids.add(variant.id())) {
                throw new IllegalArgumentException("Variant IDs must be unique");
            }

            if (variant.weight() > 0) {
                enabled.add(variant);
            }
        }

        if (enabled.isEmpty()) {
            throw new IllegalArgumentException("At least one variant must have positive weight");
        }

        Collections.sort(enabled);
        // Sum in canonical order so definition ordering cannot change assignments.
        double total = 0;
        for (RegionVariant variant : enabled) {
            total += variant.weight();
        }

        this.seed = mix(worldSeed ^ hash(biome) ^ OWNER_SALT);
        this.geometry = geometry;
        this.variants = List.copyOf(enabled);
        this.totalWeight = total;
    }

    public RegionGeometry geometry() {

        return geometry;
    }

    public Site site(int cellX, int cellZ) {

        long key = key(cellX, cellZ);
        return new Site(cellX, cellZ, key, position(cellX, key) * geometry.size(),
            position(cellZ, key ^ POSITION_SALT) * geometry.size(), owner(key));
    }

    private int nearest(double blockX, double blockZ, double[] distances, long[] keys) {

        if (!Double.isFinite(blockX) || !Double.isFinite(blockZ)
            || Math.abs(blockX) > 30_000_000 || Math.abs(blockZ) > 30_000_000) {
            throw new IllegalArgumentException("Sample coordinates must be within Minecraft world bounds");
        }

        double x = blockX / geometry.size();
        double z = blockZ / geometry.size();
        int cellX = (int) Math.floor(x);
        int cellZ = (int) Math.floor(z);
        double nearest = Double.POSITIVE_INFINITY;
        int nearestIndex = 0;
        int index = 0;
        // Outside this window, sites are >=2.3 cells away. The local site is <=sqrt(0.98) away.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                long key = key(cellX + dx, cellZ + dz);
                double sx = position(cellX + dx, key);
                double sz = position(cellZ + dz, key ^ POSITION_SALT);
                double distance = Math.hypot(x - sx, z - sz);
                distances[index] = distance;
                keys[index] = key;
                if (distance < nearest) {
                    nearest = distance;
                    nearestIndex = index;
                }

                index++;
            }
        }

        return nearestIndex;
    }

    private static double influence(double gap) {

        return 1 - gap * gap * (3 - 2 * gap);
    }

    /**
     * Worker-local buffers shared across queries, with no retained positions or worlds.
     */
    public static final class Scratch {

        private final double[] distances = new double[25];
        private final long[] keys = new long[25];
        private final double[] weights = new double[MAX_VARIANTS];

        public double weight(int group) {

            return weights[group];
        }
    }

    /**
     * Returns the sole contributing group, or -1 when weighted selection is required.
     */
    public int accumulate(int x, int z, Map<String, Integer> indices, Scratch scratch) {

        int closest = nearest(x, z, scratch.distances, scratch.keys);
        int first = indices.get(owner(scratch.keys[closest]));
        if (geometry.blending() == 0 || variants.size() == 1) {
            return first;
        }

        double nearest = scratch.distances[closest];
        int single = first;
        double total = 0;
        Arrays.fill(scratch.weights, 0, indices.size(), 0);
        for (int i = 0; i < scratch.distances.length; i++) {
            double gap = (scratch.distances[i] - nearest) / geometry.blending();
            if (gap >= 1) {
                continue;
            }

            int group = indices.get(owner(scratch.keys[i]));
            if (group != first) {
                single = -1;
            }

            double contribution = influence(gap);
            scratch.weights[group] += contribution;
            total += contribution;
        }

        if (single < 0) {
            for (int i = 0; i < indices.size(); i++) {
                scratch.weights[i] /= total;
            }
        }

        return single;
    }

    public Sample sample(double blockX, double blockZ) {

        double[] distances = new double[25];
        long[] keys = new long[25];
        int nearestIndex = nearest(blockX, blockZ, distances, keys);
        double nearest = distances[nearestIndex];
        String owner = owner(keys[nearestIndex]);
        if (geometry.blending() == 0 || variants.size() == 1) {
            return new Sample(keys[nearestIndex], owner, Map.of(owner, 1.0));
        }

        var weights = new LinkedHashMap<String, Double>();
        double total = 0;
        for (int i = 0; i < distances.length; i++) {
            double gap = (distances[i] - nearest) / geometry.blending();
            if (gap >= 1) {
                continue;
            }

            double contribution = influence(gap);
            String variant = owner(keys[i]);
            weights.put(variant, weights.getOrDefault(variant, 0.0) + contribution);
            total += contribution;
        }

        for (var entry : weights.entrySet()) {
            entry.setValue(entry.getValue() / total);
        }

        return new Sample(keys[nearestIndex], owner, weights);
    }

    /**
     * Conservative local owner set; distance differences are at most twice the query radius.
     */
    public Set<String> contributors(double centerX, double centerZ, double radius) {

        if (!Double.isFinite(radius) || radius < 0 || radius > 1024) {
            throw new IllegalArgumentException("Query radius must be between 0 and 1024 blocks");
        }

        // Validate coordinates using the same bounds as ordinary samples.
        sample(centerX, centerZ);
        double x = centerX / geometry.size();
        double z = centerZ / geometry.size();
        int cellX = (int) Math.floor(x);
        int cellZ = (int) Math.floor(z);
        double nearest = Double.POSITIVE_INFINITY;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                long key = key(cellX + dx, cellZ + dz);
                nearest = Math.min(nearest, Math.hypot(x - position(cellX + dx, key),
                    z - position(cellZ + dz, key ^ POSITION_SALT)));
            }
        }

        double limit = nearest + geometry.blending() + 2 * radius / geometry.size();
        int reach = (int) Math.ceil(limit) + 1;
        var result = new HashSet<String>();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                long key = key(cellX + dx, cellZ + dz);
                double distance = Math.hypot(x - position(cellX + dx, key),
                    z - position(cellZ + dz, key ^ POSITION_SALT));
                if (distance <= limit + 1e-12) {
                    result.add(owner(key));
                }
            }
        }

        return Set.copyOf(result);
    }

    private String owner(long regionKey) {

        double target = unit(regionKey ^ OWNER_SALT) * totalWeight;
        double cumulative = 0;
        for (RegionVariant variant : variants) {
            cumulative += variant.weight();
            if (target < cumulative) {
                return variant.id();
            }
        }

        return variants.getLast().id();
    }

    private long key(int x, int z) {

        return mix(seed ^ ((long) x * X_SALT) ^ ((long) z * Z_SALT));
    }

    private static double position(int cell, long key) {

        return cell + 0.5 + (unit(key) - 0.5) * (2 * RegionGeometry.SITE_JITTER);
    }

    private static long hash(String text) {

        long result = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) {
            result = (result ^ text.charAt(i)) * 0x100000001b3L;
        }

        return result;
    }

    private static double unit(long value) {

        return (mix(value) >>> 11) * 0x1.0p-53;
    }

    private static long mix(long value) {

        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }

    public record Site(int cellX, int cellZ, long key, double x, double z, String variant) {

    }

    public record Sample(long regionKey, String variant, Map<String, Double> weights) {

        public Sample {

            weights = Map.copyOf(weights);
        }

        public double weight(String variantId) {

            return weights.getOrDefault(variantId, 0.0);
        }
    }
}
