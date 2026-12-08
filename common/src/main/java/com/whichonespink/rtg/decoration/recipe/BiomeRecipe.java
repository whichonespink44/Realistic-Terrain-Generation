package com.whichonespink.rtg.decoration.recipe;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.JsonAdapter;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.region.DecorationRegions;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.nativefeature.VanillaDecorationBaseline;

/**
 * Stores a biome's independent decoration variants and shared native-feature policy and deposit limits.
 *
 * <p>Collections are copied on construction, brush ids must be unique, and a recipe can contain at most
 * 64 brushes per variant. Legacy recipes retain their original JSON shape. Editing methods return new recipes. Changing the bulk suppression mode clears individual
 * vegetation/local-feature overrides, while vanillaFirst selects which decoration phase runs the brushes.
 *
 * <p>Native-feature policy applies to vegetation and the audited local-modification features. Explicit
 * overrides take precedence within that scope. VanillaDecorationBaseline identifies the original features
 * by biome and id rather than treating every minecraft feature as part of the baseline.
 */
@JsonAdapter(BiomeRecipe.Adapter.class)
public record BiomeRecipe(boolean suppressVanilla, boolean suppressAll, Map<String, Boolean> overrides,
                          List<Brush> brushes, Map<String, OreDeposits.Limit> depositLimits, boolean vanillaFirst,
                          List<DecorationVariant> variants) {

    public BiomeRecipe(boolean vanilla, boolean all, Map<String, Boolean> overrides, List<Brush> brushes,
                       Map<String, OreDeposits.Limit> limits, boolean vanillaFirst) {

        this(vanilla, all, overrides, brushes, limits, vanillaFirst, null);
    }

    public BiomeRecipe(boolean vanilla, boolean all, Map<String, Boolean> overrides, List<Brush> brushes,
                       Map<String, OreDeposits.Limit> limits) {

        this(vanilla, all, overrides, brushes, limits, false);
    }

    public BiomeRecipe(boolean vanilla, boolean all, Map<String, Boolean> overrides, List<Brush> brushes) {

        this(vanilla, all, overrides, brushes, Map.of());
    }

    public BiomeRecipe {

        depositLimits = depositLimits == null ? Map.of() : Map.copyOf(depositLimits);
        for (var id : depositLimits.keySet()) {
            Identifier.parse(id);
        }

        overrides = overrides == null ? Map.of() : Map.copyOf(overrides);
        if (variants != null) {
            variants = List.copyOf(variants);
            if (variants.isEmpty() || variants.size() > DecorationRegions.MAX_VARIANTS) {
                throw new IllegalArgumentException("Expected 1 to " + DecorationRegions.MAX_VARIANTS + " variants");
            }

            if (brushes != null && !brushes.isEmpty()) {
                throw new IllegalArgumentException("Use either legacy brushes or variants, not both");
            }

            var variantIds = new HashSet<String>();
            boolean eligible = false;
            for (DecorationVariant variant : variants) {
                if (!variantIds.add(variant.id())) {
                    throw new IllegalArgumentException("Duplicate variant ID " + variant.id());
                }

                eligible |= variant.weight() > 0;
            }

            if (!eligible) {
                throw new IllegalArgumentException("At least one variant must have positive weight");
            }

            brushes = null;
        }
        else {
            brushes = brushes == null ? List.of() : List.copyOf(brushes);
        }
        if (brushes != null && brushes.size() > 64) {
            throw new IllegalArgumentException("Maximum 64 brushes per biome");
        }

        var ids = new HashSet<String>();
        for (var b : brushes == null ? List.<Brush>of() : brushes) {
            if (!ids.add(b.id())) {
                throw new IllegalArgumentException("Duplicate brush ID");
            }
        }
    }

    public BiomeRecipe deposit(String id, OreDeposits.Limit value) {

        var m = new TreeMap<>(depositLimits);
        if (value == null) {
            m.remove(id);
        }
        else {
            m.put(id, value);
        }

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, brushes, m, vanillaFirst, variants);
    }

    public BiomeRecipe vanillaFirst(boolean value) {

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, brushes, depositLimits, value, variants);
    }

    public static BiomeRecipe empty() {

        return new BiomeRecipe(false, false, Map.of(), List.of());
    }

    public boolean allows(String biome, String feature, int stage) {

        if (stage == 4) {
            return !surfaceStructures(biome).contains(feature) || overrides.getOrDefault(feature, true);
        }

        if (!surfaceStage(stage) || (stage == 2 && !VanillaDecorationBaseline.contains(biome, feature))) {
            return true;
        }

        Boolean own = overrides.get(feature);
        if (own != null) {
            return own;
        }
        else {
            return !suppressAll && !(suppressVanilla && VanillaDecorationBaseline.contains(biome,
                feature));
        }
    }

    public BiomeRecipe mode(boolean vanilla, boolean all) {

        var retained = new TreeMap<String, Boolean>();
        for (var entry : overrides.entrySet()) {
            if (surfaceStructure(entry.getKey())) {
                retained.put(entry.getKey(), entry.getValue());
            }
        }

        return new BiomeRecipe(vanilla, all, retained, brushes, depositLimits, vanillaFirst, variants);
    }

    public BiomeRecipe toggle(String id, boolean enabled) {

        var m = new TreeMap<>(overrides);
        m.put(id, enabled);
        return new BiomeRecipe(suppressVanilla, suppressAll, m, brushes, depositLimits, vanillaFirst, variants);
    }

    public BiomeRecipe brushes(List<Brush> b) {

        if (variants == null) {
            return new BiomeRecipe(suppressVanilla, suppressAll, overrides, b, depositLimits, vanillaFirst);
        }

        var replacement = new ArrayList<>(variants);
        replacement.set(0, replacement.getFirst().brushes(b));
        return variants(replacement);
    }

    public boolean hasExplicitVariants() {

        return variants != null;
    }

    public List<DecorationVariant> variants() {

        if (variants == null) {
            return List.of(new DecorationVariant("rtg:default", "Default", 1, brushes));
        }

        return variants;
    }

    // Legacy callers address the first variant; variant-aware callers select by ID.
    public List<Brush> brushes() {

        if (variants == null) {
            return brushes;
        }

        return variants.getFirst().brushes();
    }

    public BiomeRecipe variants(List<DecorationVariant> replacement) {

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, null, depositLimits,
            vanillaFirst, List.copyOf(replacement));
    }

    public static List<String> surfaceStructures(String biome) {

        return switch (biome) {
            case "minecraft:ice_spikes" -> List.of("minecraft:ice_spike", "minecraft:ice_patch");
            case "minecraft:desert" -> List.of("minecraft:desert_well");
            case "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean" -> List.of("minecraft:blue_ice");
            default -> List.of();
        };
    }

    public static boolean surfaceStructure(String feature) {

        return feature.equals("minecraft:ice_spike") || feature.equals("minecraft:ice_patch")
            || feature.equals("minecraft:desert_well") || feature.equals("minecraft:blue_ice");
    }

    // LOCAL_MODIFICATIONS is restricted to an audited set when using the vanilla bulk action.
    public static boolean surfaceStage(int step) {

        return step == 9 || step == 2 || step == 4;
    }

    private record Saved(boolean suppressVanilla, boolean suppressAll, Map<String, Boolean> overrides,
                         List<Brush> brushes, Map<String, OreDeposits.Limit> depositLimits, boolean vanillaFirst,
                         List<DecorationVariant> variants) {

    }

    public static final class Adapter implements JsonSerializer<BiomeRecipe>, JsonDeserializer<BiomeRecipe> {

        @Override
        public JsonElement serialize(BiomeRecipe value, Type type, JsonSerializationContext context) {

            return context.serialize(new Saved(value.suppressVanilla, value.suppressAll, value.overrides,
                value.brushes, value.depositLimits, value.vanillaFirst, value.variants));
        }

        @Override
        public BiomeRecipe deserialize(JsonElement json, Type type, JsonDeserializationContext context) {

            Saved value = context.deserialize(json, Saved.class);
            return new BiomeRecipe(value.suppressVanilla, value.suppressAll, value.overrides,
                value.brushes, value.depositLimits, value.vanillaFirst, value.variants);
        }
    }

}
