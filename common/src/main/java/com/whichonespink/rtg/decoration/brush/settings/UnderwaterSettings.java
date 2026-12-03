package com.whichonespink.rtg.decoration.brush.settings;

import java.lang.reflect.Type;
import java.util.List;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;

import com.whichonespink.rtg.decoration.feature.boulder.SubmergedRockSettings;
import com.whichonespink.rtg.decoration.feature.submergedlog.SubmergedLogSettings;
import com.whichonespink.rtg.decoration.feature.submergedroot.SubmergedRootSettings;

/**
 * Stores underwater brush settings while keeping their shared saved payload intact.
 *
 * <p>Placement controls are separated from submerged rock, log and root dimensions. The same saved size
 * range feeds those feature-specific settings, and the copied weighted palette selects the material.
 *
 * <p>Construction validates ranges and palette size. Editing methods return new instances and keep
 * paired minimum and maximum values ordered. The Gson adapter and value comparisons use the flat
 * payload rather than the internal grouping of settings.
 */
@JsonAdapter(UnderwaterSettings.Adapter.class)
public final class UnderwaterSettings {

    private final UnderwaterPlacementSettings placement;
    private final SubmergedRockSettings rocks;
    private final SubmergedLogSettings logs;
    private final SubmergedRootSettings roots;
    private final List<WeightedBlock> palette;

    public UnderwaterSettings(int spread, int samples, int minSize, int maxSize, int minHeight, int maxHeight,
                              int minDepth, int maxDepth, int bankReach, List<WeightedBlock> palette) {

        palette = palette == null ? List.of() : List.copyOf(palette);
        if (spread < 0 || spread > 6 || samples < 1 || samples > 32 || minSize < 1 || maxSize > 8
            || minSize > maxSize || minHeight < 1 || maxHeight > 6 || minHeight > maxHeight || minDepth < 1
            || maxDepth > UnderwaterPlacementSettings.MAX_WATER_DEPTH || minDepth > maxDepth || bankReach < 0 || bankReach > 12 || palette.size() > 32) {
            throw new IllegalArgumentException("Invalid underwater brush settings");
        }

        this.placement = new UnderwaterPlacementSettings(spread, samples, minDepth, maxDepth, bankReach);
        this.rocks = new SubmergedRockSettings(minSize, maxSize, minHeight, maxHeight);
        this.logs = new SubmergedLogSettings(minSize, maxSize);
        this.roots = new SubmergedRootSettings(minSize, maxSize);
        this.palette = palette;
    }

    public UnderwaterPlacementSettings placement() {

        return placement;
    }

    public SubmergedRockSettings rocks() {

        return rocks;
    }

    public SubmergedLogSettings logs() {

        return logs;
    }

    public SubmergedRootSettings roots() {

        return roots;
    }

    public List<WeightedBlock> palette() {

        return palette;
    }

    public int spread() {

        return placement.spread();
    }

    public int samples() {

        return placement.samples();
    }

    public int minSize() {

        return rocks.minSize();
    }

    public int maxSize() {

        return rocks.maxSize();
    }

    public int minHeight() {

        return rocks.minHeight();
    }

    public int maxHeight() {

        return rocks.maxHeight();
    }

    public int minDepth() {

        return placement.minDepth();
    }

    public int maxDepth() {

        return placement.maxDepth();
    }

    public int bankReach() {

        return placement.bankReach();
    }

    public UnderwaterSettings palette(List<WeightedBlock> v) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), minHeight(), maxHeight(),
            minDepth(), maxDepth(), bankReach(), v);
    }

    public UnderwaterSettings spread(int value) {

        return new UnderwaterSettings(value, samples(), minSize(), maxSize(), minHeight(), maxHeight(), minDepth(),
            maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings samples(int value) {

        return new UnderwaterSettings(spread(), value, minSize(), maxSize(), minHeight(), maxHeight(), minDepth(),
            maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings minSize(int value) {

        return new UnderwaterSettings(spread(), samples(), value, Math.max(value, maxSize()), minHeight(),
            maxHeight(), minDepth(), maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings maxSize(int value) {

        return new UnderwaterSettings(spread(), samples(), Math.min(minSize(), value), value, minHeight(),
            maxHeight(), minDepth(), maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings minHeight(int value) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), value, Math.max(value,
            maxHeight()), minDepth(), maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings maxHeight(int value) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), Math.min(minHeight(), value),
            value, minDepth(), maxDepth(), bankReach(), palette);
    }

    public UnderwaterSettings minDepth(int value) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), minHeight(), maxHeight(), value,
            Math.max(value, maxDepth()), bankReach(), palette);
    }

    public UnderwaterSettings maxDepth(int value) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), minHeight(), maxHeight(),
            Math.min(minDepth(), value), value, bankReach(), palette);
    }

    public UnderwaterSettings bankReach(int value) {

        return new UnderwaterSettings(spread(), samples(), minSize(), maxSize(), minHeight(), maxHeight(),
            minDepth(), maxDepth(), value, palette);
    }

    private Payload payload() {

        return new Payload(spread(), samples(), minSize(), maxSize(), minHeight(), maxHeight(), minDepth(),
            maxDepth(), bankReach(), palette());
    }

    @Override
    public boolean equals(Object other) {

        return other instanceof UnderwaterSettings settings && payload().equals(settings.payload());
    }

    @Override
    public int hashCode() {

        return payload().hashCode();
    }

    @Override
    public String toString() {

        return "UnderwaterSettings" + payload().toString().substring("Payload".length());
    }

    private record Payload(int spread, int samples, int minSize, int maxSize, int minHeight, int maxHeight,
                           int minDepth, int maxDepth, int bankReach, List<WeightedBlock> palette) {

    }

    public static final class Adapter implements JsonSerializer<UnderwaterSettings>,
        JsonDeserializer<UnderwaterSettings> {

        @Override
        public JsonElement serialize(UnderwaterSettings value, Type type, JsonSerializationContext context) {

            return context.serialize(value.payload());
        }

        @Override
        public UnderwaterSettings deserialize(JsonElement json, Type type, JsonDeserializationContext context) {

            Payload value = context.deserialize(json, Payload.class);
            return new UnderwaterSettings(value.spread(), value.samples(), value.minSize(), value.maxSize(),
                value.minHeight(), value.maxHeight(), value.minDepth(), value.maxDepth(), value.bankReach(),
                value.palette());
        }
    }
}
