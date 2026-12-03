package com.whichonespink.rtg.decoration.recipe;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.nativefeature.VanillaDecorationBaseline;

/**
 * Stores one biome's brush list, native-feature policy and deposit limits.
 *
 * <p>Collections are copied on construction, brush ids must be unique, and a recipe can contain at most
 * 64 brushes. Editing methods return new recipes. Changing the bulk suppression mode clears individual
 * vegetation/local-feature overrides, while vanillaFirst selects which decoration phase runs the brushes.
 *
 * <p>Native-feature policy applies to vegetation and the audited local-modification features. Explicit
 * overrides take precedence within that scope. VanillaDecorationBaseline identifies the original features
 * by biome and id rather than treating every minecraft feature as part of the baseline.
 */
public record BiomeRecipe(boolean suppressVanilla, boolean suppressAll, Map<String, Boolean> overrides,
                          List<Brush> brushes, Map<String, OreDeposits.Limit> depositLimits, boolean vanillaFirst) {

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
        brushes = brushes == null ? List.of() : List.copyOf(brushes);
        if (brushes.size() > 64) {
            throw new IllegalArgumentException("Maximum 64 brushes per biome");
        }

        var ids = new HashSet<String>();
        for (var b : brushes) {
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

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, brushes, m, vanillaFirst);
    }

    public BiomeRecipe vanillaFirst(boolean value) {

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, brushes, depositLimits, value);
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

        return new BiomeRecipe(vanilla, all, retained, brushes, depositLimits, vanillaFirst);
    }

    public BiomeRecipe toggle(String id, boolean enabled) {

        var m = new TreeMap<>(overrides);
        m.put(id, enabled);
        return new BiomeRecipe(suppressVanilla, suppressAll, m, brushes, depositLimits, vanillaFirst);
    }

    public BiomeRecipe brushes(List<Brush> b) {

        return new BiomeRecipe(suppressVanilla, suppressAll, overrides, b, depositLimits, vanillaFirst);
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
}
