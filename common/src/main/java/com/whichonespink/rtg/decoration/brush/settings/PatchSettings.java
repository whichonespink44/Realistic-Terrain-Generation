package com.whichonespink.rtg.decoration.brush.settings;

import java.lang.reflect.Type;
import java.util.List;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;

import com.whichonespink.rtg.decoration.feature.boulder.BoulderSettings;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverageSettings;
import com.whichonespink.rtg.decoration.feature.fireflybush.FireflyBushSettings;

/**
 * Stores shared patch controls and the feature-specific settings carried by their saved format.
 *
 * <p>Spread, samples, size and material variants describe work within a brush attempt. BrushDistribution
 * separately controls how often those attempts run. Boulder dimensions and chance, firefly-bush burial
 * and BrushOptions are exposed through their own settings objects.
 *
 * <p>Construction validates ranges and copies the palette. Zero dimension pairs derive initial boulder
 * dimensions from size. Editing methods rebuild the object, while the Gson adapter preserves the flat
 * payload used by existing recipes.
 */
@JsonAdapter(PatchSettings.Adapter.class)
public final class PatchSettings {

    private final SnowCoverageSettings snowCoverage;
    private final int spread;
    private final int samples;
    private final int minSize;
    private final int maxSize;
    private final boolean waterEdge;
    private final List<WeightedBlock> variants;
    private final BrushOptions options;
    private final BoulderSettings boulder;
    private final FireflyBushSettings fireflyBush;

    public PatchSettings(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                         List<WeightedBlock> variants) {

        this(spread, samples, minSize, maxSize, burial, waterEdge, variants, 0, 0, 0, 0, 10);
    }

    public PatchSettings(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                         List<WeightedBlock> variants, int minHeight, int maxHeight) {

        this(spread, samples, minSize, maxSize, burial, waterEdge, variants, minHeight, maxHeight, 0, 0, 10);
    }

    public PatchSettings(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                         List<WeightedBlock> variants, int minHeight, int maxHeight, int minWidth, int maxWidth,
                         int boulderChance) {

        this(spread, samples, minSize, maxSize, burial, waterEdge, variants, minHeight, maxHeight, minWidth, maxWidth,
            boulderChance, BrushOptions.defaults());
    }

    public PatchSettings(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                         List<WeightedBlock> variants, int minHeight, int maxHeight, int minWidth, int maxWidth,
                         int boulderChance, BrushOptions options) {

        this(spread, samples, minSize, maxSize, burial, waterEdge, variants, minHeight, maxHeight,
            minWidth, maxWidth, boulderChance, options, SnowCoverageSettings.defaults());
    }

    private PatchSettings(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                          List<WeightedBlock> variants, int minHeight, int maxHeight, int minWidth, int maxWidth,
                          int boulderChance, BrushOptions options, SnowCoverageSettings snowCoverage) {

        this.snowCoverage = snowCoverage == null ? SnowCoverageSettings.defaults() : snowCoverage;
        options = options == null ? BrushOptions.defaults() : options;

        if (minWidth == 0 && maxWidth == 0) {
            minWidth = Math.clamp(minSize * 2 + 1, 3, 7);
            maxWidth = Math.min(7, maxSize * 2 + 1);
        }

        if (minHeight == 0 && maxHeight == 0) {
            minHeight = Math.min(8, minSize + 1);
            maxHeight = Math.min(8, maxSize + 1);
        }

        if (spread < 0 || spread > 8 || samples < 1 || samples > 64 || minSize < 1 || maxSize < minSize
            || maxSize > 32) {
            throw new IllegalArgumentException("Invalid patch settings");
        }

        variants = variants == null ? List.of() : List.copyOf(variants);
        if (variants.size() > 64) {
            throw new IllegalArgumentException("Too many materials");
        }

        this.spread = spread;
        this.samples = samples;
        this.minSize = minSize;
        this.maxSize = maxSize;
        this.waterEdge = waterEdge;
        this.variants = variants;
        this.options = options;
        boulder = new BoulderSettings(minHeight, maxHeight, minWidth, maxWidth, boulderChance);
        fireflyBush = new FireflyBushSettings(burial);
    }

    public int spread() {

        return spread;
    }

    public int samples() {

        return samples;
    }

    public int minSize() {

        return minSize;
    }

    public int maxSize() {

        return maxSize;
    }

    public int burial() {

        return fireflyBush.burial();
    }

    public boolean waterEdge() {

        return waterEdge;
    }

    public List<WeightedBlock> variants() {

        return variants;
    }

    public int minHeight() {

        return boulder.minHeight();
    }

    public int maxHeight() {

        return boulder.maxHeight();
    }

    public int minWidth() {

        return boulder.minWidth();
    }

    public int maxWidth() {

        return boulder.maxWidth();
    }

    public int boulderChance() {

        return boulder.chance();
    }

    public BrushOptions options() {

        return options;
    }

    public BoulderSettings boulder() {

        return boulder;
    }

    public FireflyBushSettings fireflyBush() {

        return fireflyBush;
    }

    public PatchSettings options(BrushOptions v) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants, minHeight(),
            maxHeight(), minWidth(), maxWidth(), boulderChance(), v, snowCoverage);
    }

    public PatchSettings variants(List<WeightedBlock> v) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, v, minHeight(), maxHeight(),
            minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings edge(boolean v) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), v, variants, minHeight(), maxHeight(),
            minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings spread(int value) {

        return new PatchSettings(value, samples, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings samples(int value) {

        return new PatchSettings(spread, value, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings minSize(int value) {

        return new PatchSettings(spread, samples, value, Math.max(value, maxSize), burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings maxSize(int value) {

        return new PatchSettings(spread, samples, Math.min(minSize, value), value, burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings burial(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, value, waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings minHeight(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            value, Math.max(value, maxHeight()), minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings maxHeight(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            Math.min(minHeight(), value), value, minWidth(), maxWidth(), boulderChance(), options, snowCoverage);
    }

    public PatchSettings minWidth(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), value, Math.max(value, maxWidth()), boulderChance(), options, snowCoverage);
    }

    public PatchSettings maxWidth(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), Math.min(minWidth(), value), value, boulderChance(), options, snowCoverage);
    }

    public PatchSettings boulderChance(int value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), value, options, snowCoverage);
    }

    public SnowCoverageSettings snowCoverage() {

        return snowCoverage;
    }

    public PatchSettings snowCoverage(SnowCoverageSettings value) {

        return new PatchSettings(spread, samples, minSize, maxSize, burial(), waterEdge, variants,
            minHeight(), maxHeight(), minWidth(), maxWidth(), boulderChance(), options, value);
    }

    private Payload payload() {

        return new Payload(spread(), samples(), minSize(), maxSize(), burial(), waterEdge(), variants(), minHeight(),
            maxHeight(), minWidth(), maxWidth(), boulderChance(), options(), snowCoverage);
    }

    @Override
    public boolean equals(Object other) {

        return other instanceof PatchSettings settings && payload().equals(settings.payload());
    }

    @Override
    public int hashCode() {

        return payload().hashCode();
    }

    @Override
    public String toString() {

        return "PatchSettings" + payload().toString().substring("Payload".length());
    }

    private record Payload(int spread, int samples, int minSize, int maxSize, int burial, boolean waterEdge,
                           List<WeightedBlock> variants, int minHeight, int maxHeight, int minWidth, int maxWidth,
                           int boulderChance, BrushOptions options, SnowCoverageSettings snowCoverage) {

    }

    public static final class Adapter implements JsonSerializer<PatchSettings>, JsonDeserializer<PatchSettings> {

        @Override
        public JsonElement serialize(PatchSettings value, Type type, JsonSerializationContext context) {

            var json = context.serialize(value.payload()).getAsJsonObject();
            if (value.snowCoverage().equals(SnowCoverageSettings.defaults())) {
                json.remove("snowCoverage");
            }

            return json;
        }

        @Override
        public PatchSettings deserialize(JsonElement json, Type type, JsonDeserializationContext context) {

            Payload value = context.deserialize(json, Payload.class);
            return new PatchSettings(value.spread(), value.samples(), value.minSize(), value.maxSize(),
                value.burial(), value.waterEdge(), value.variants(), value.minHeight(), value.maxHeight(),
                value.minWidth(), value.maxWidth(), value.boulderChance(), value.options(), value.snowCoverage());
        }
    }
}
