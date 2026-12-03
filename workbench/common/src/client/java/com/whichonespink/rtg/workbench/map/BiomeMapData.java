package com.whichonespink.rtg.workbench.map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Holds a sampled map raster, biome counts and estimated terrain statistics.
 *
 * <p>Sampling uses a caller-supplied lookup with cancellation and progress callbacks. The raster
 * stores biome IDs, estimated heights and terrain families rather than blocks or chunks.</p>
 *
 * <p>Its biome palette is for map display. Those swatches aren't the biome tint colours used
 * to render the world.</p>
 */
public final class BiomeMapData {

    private static final MapTerrain.Family[] FAMILIES = MapTerrain.Family.values();
    private final int centreX, centreZ, span, size;
    private final List<String> biomes;
    private final float[] heights;
    private final byte[] families;
    private final Map<String, Integer> counts;
    private final double minHeight, maxHeight, meanHeight;
    private final int submerged, marine;

    private BiomeMapData(int centreX, int centreZ, int span, int size, List<String> biomes, float[] heights, byte[] families) {

        if (span < 1000 || span > 16000 || size < 1 || size > 500 || biomes.size() != size * size) {
            throw new IllegalArgumentException("Invalid map bounds");
        }

        this.centreX = centreX;
        this.centreZ = centreZ;
        this.span = span;
        this.size = size;
        this.biomes = List.copyOf(biomes);
        this.heights = heights;
        this.families = families;
        var counts = new TreeMap<String, Integer>();
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY, sum = 0;
        int wet = 0, ocean = 0;
        for (int i = 0; i < heights.length; i++) {
            double h = heights[i];
            min = Math.min(min, h);
            max = Math.max(max, h);
            sum += h;
            if (h < 63) {
                wet++;
            }

            if (biomes.get(i).contains("ocean")) {
                ocean++;
            }

            counts.merge(biomes.get(i), 1, Integer::sum);
        }

        this.counts = Collections.unmodifiableMap(counts);
        minHeight = min;
        maxHeight = max;
        meanHeight = sum / heights.length;
        submerged = wet;
        marine = ocean;
    }

    public int centreX() {

        return centreX;
    }

    public int centreZ() {

        return centreZ;
    }

    public int span() {

        return span;
    }

    public int size() {

        return size;
    }

    public List<String> biomes() {

        return biomes;
    }

    public Map<String, Integer> counts() {

        return counts;
    }

    public double minHeight() {

        return minHeight;
    }

    public double maxHeight() {

        return maxHeight;
    }

    public double meanHeight() {

        return meanHeight;
    }

    public double percent(int count) {

        return count * 100.0 / (size * size);
    }

    public int submerged() {

        return submerged;
    }

    public int marine() {

        return marine;
    }

    public static int coordinate(int centre, int span, int size, int cell) {

        return MapTileCache.coordinate(centre, span, size, cell);
    }

    public int x(int cell) {

        return coordinate(centreX, span, size, cell);
    }

    public int z(int cell) {

        return coordinate(centreZ, span, size, cell);
    }

    public String biome(int x, int z) {

        return biomes.get(z * size + x);
    }

    public float height(int x, int z) {

        return heights[z * size + x];
    }

    public MapTerrain.Family family(int x, int z) {

        return FAMILIES[families[z * size + x]];
    }

    public record Sample(String biome, float height, MapTerrain.Family family) {

    }

    public static BiomeMapData sample(int x, int z, int span, int size, BiFunction<Integer, Integer, String> lookup, BooleanSupplier cancelled, IntConsumer progress) {

        return sampleTerrain(x, z, span, size, (xx, zz) -> new Sample(lookup.apply(xx, zz), 63, MapTerrain.Family.UPLANDS), cancelled, progress);
    }

    public static BiomeMapData sampleTerrain(int x, int z, int span, int size, BiFunction<Integer, Integer, Sample> lookup, BooleanSupplier cancelled, IntConsumer progress) {

        if (span < 1000 || span > 16000 || size < 1 || size > 500) {
            throw new IllegalArgumentException("Invalid map bounds");
        }

        var result = new ArrayList<String>(size * size);
        var palette = new HashMap<String, String>();
        var heights = new float[size * size];
        var families = new byte[size * size];
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) {
                if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                    throw new CancellationException();
                }

                var point = lookup.apply(coordinate(x, span, size, col), coordinate(z, span, size, row));
                if (!Float.isFinite(point.height())) {
                    throw new IllegalArgumentException("Non-finite map height");
                }

                String id = point.biome().replace("minecraft:", "");
                result.add(palette.computeIfAbsent(id, k -> k));
                heights[row * size + col] = point.height();
                families[row * size + col] = (byte) point.family().ordinal();
            }

            progress.accept((row + 1) * 100 / size);
        }

        return new BiomeMapData(x, z, span, size, result, heights, families);
    }

    public static String name(String id) {

        return id.replace('_', ' ');
    }

    private static final Map<String, Integer> COLOURS = Map.ofEntries(
        Map.entry("plains", 0xFFA9BF63),
        Map.entry("sunflower_plains", 0xFFDED46B),
        Map.entry("forest", 0xFF287C38),
        Map.entry("flower_forest", 0xFF77AF72),
        Map.entry("birch_forest", 0xFF8BAF48),
        Map.entry("old_growth_birch_forest", 0xFFBCD495),
        Map.entry("dark_forest", 0xFF213F29),
        Map.entry("pale_garden", 0xFFADB0AA),
        Map.entry("desert", 0xFFECD99A),
        Map.entry("savanna", 0xFFB7A54D),
        Map.entry("savanna_plateau", 0xFF877B30),
        Map.entry("windswept_savanna", 0xFFD5B773),
        Map.entry("badlands", 0xFFBB663F),
        Map.entry("wooded_badlands", 0xFF855A37),
        Map.entry("eroded_badlands", 0xFFE39B67),
        Map.entry("jungle", 0xFF146B58),
        Map.entry("sparse_jungle", 0xFF57AB86),
        Map.entry("bamboo_jungle", 0xFFB3DF35),
        Map.entry("swamp", 0xFF626B3E),
        Map.entry("mangrove_swamp", 0xFF858D66),
        Map.entry("taiga", 0xFF34766C),
        Map.entry("old_growth_pine_taiga", 0xFF15564F),
        Map.entry("old_growth_spruce_taiga", 0xFF254948),
        Map.entry("snowy_taiga", 0xFF9ACCC4),
        Map.entry("meadow", 0xFFCBD67F),
        Map.entry("cherry_grove", 0xFFEC9EC4),
        Map.entry("grove", 0xFF87A0A8),
        Map.entry("snowy_slopes", 0xFFD6E5EC),
        Map.entry("jagged_peaks", 0xFFF0F3FF),
        Map.entry("frozen_peaks", 0xFFA9D2F4),
        Map.entry("stony_peaks", 0xFFAAA199),
        Map.entry("windswept_hills", 0xFF7D806D),
        Map.entry("windswept_gravelly_hills", 0xFF595B69),
        Map.entry("windswept_forest", 0xFF486947),
        Map.entry("snowy_plains", 0xFFE2F5F1),
        Map.entry("ice_spikes", 0xFF76CBF0),
        Map.entry("river", 0xFF369DE5),
        Map.entry("frozen_river", 0xFFB2E0FA),
        Map.entry("beach", 0xFFF6ECB9),
        Map.entry("snowy_beach", 0xFFF8FFFA),
        Map.entry("stony_shore", 0xFFC2B9A6),
        Map.entry("mushroom_fields", 0xFF9E5AA0),
        Map.entry("warm_ocean", 0xFF2295A5),
        Map.entry("lukewarm_ocean", 0xFF19709F),
        Map.entry("ocean", 0xFF245184),
        Map.entry("cold_ocean", 0xFF3C5B99),
        Map.entry("frozen_ocean", 0xFF637EBA),
        Map.entry("deep_lukewarm_ocean", 0xFF16466B),
        Map.entry("deep_ocean", 0xFF172C52),
        Map.entry("deep_cold_ocean", 0xFF283A74),
        Map.entry("deep_frozen_ocean", 0xFF414E84));

    public static int colour(String id) {

        return COLOURS.getOrDefault(id, 0xFF000000 | (id.hashCode() & 0x7F7F7F) | 0x404040);
    }
}
