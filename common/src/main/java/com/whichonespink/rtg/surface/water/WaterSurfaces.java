package com.whichonespink.rtg.surface.water;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Stores shared inland bed and bank treatments, per-biome overrides and independent painting policies.
 * The overrides map contains bank treatments, while bedOverrides contains bed treatments.
 *
 * <p>Automatic mode respects preservation tags, Preserve disables painting, and Paint explicitly enables
 * the selected treatment. Missing shared treatments default to disabled for saved data, while defaults()
 * creates enabled treatments. Collections are copied and edits return new settings.
 *
 * <p>Treatments validate palette weights, noise controls and painting extents. Weights influence material
 * selection rather than guaranteeing exact area percentages. BankShape adds optional continuous widths.
 */
public record WaterSurfaces(Treatment beds, Treatment banks, Map<String, Treatment> overrides,
                            Map<String, Policy> policies, Map<String, Treatment> bedOverrides) {

    public enum Mode {
        AUTOMATIC, PRESERVE, PAINT;

        public Mode next() {

            return values()[(ordinal() + 1) % values().length];
        }

        public String label() {

            return switch (this) {
                case AUTOMATIC -> "Automatic";
                case PRESERVE -> "Preserve existing surface";
                case PAINT -> "Paint";
            };
        }
    }

    public record Policy(Mode beds, Mode banks) {

        public Policy {

            beds = beds == null ? Mode.AUTOMATIC : beds;
            banks = banks == null ? Mode.AUTOMATIC : banks;
        }
    }

    public WaterSurfaces(Treatment beds, Treatment banks, Map<String, Treatment> overrides) {

        this(beds, banks, overrides, Map.of());
    }

    public WaterSurfaces(Treatment beds, Treatment banks, Map<String, Treatment> overrides, Map<String, Policy> policies) {

        this(beds, banks, overrides, policies, Map.of());
    }

    public WaterSurfaces {

        bedOverrides = bedOverrides == null ? Map.of() : Map.copyOf(bedOverrides);
        bedOverrides.keySet().forEach(net.minecraft.resources.Identifier::parse);
        policies = policies == null ? Map.of() : Map.copyOf(policies);
        policies.keySet().forEach(net.minecraft.resources.Identifier::parse);
        beds = beds == null ? Treatment.bed().enabled(false) : beds;
        banks = banks == null ? Treatment.bank().enabled(false) : banks;
        overrides = overrides == null ? Map.of() : Map.copyOf(overrides);
        overrides.keySet().forEach(net.minecraft.resources.Identifier::parse);
    }

    public boolean active() {

        return bedOverrides.values().stream().anyMatch(Treatment::enabled) || beds.enabled() || banks.enabled() || overrides.values().stream().anyMatch(Treatment::enabled) || policies.values().stream().anyMatch(p -> p.beds() == Mode.PAINT || p.banks() == Mode.PAINT);
    }

    public static WaterSurfaces disabled() {

        return new WaterSurfaces(null, null, null);
    }

    public static WaterSurfaces defaults() {

        return new WaterSurfaces(Treatment.bed(), Treatment.bank(), Map.of());
    }

    public Treatment bed(String biome) {

        return bedOverrides.getOrDefault(biome, beds);
    }

    public WaterSurfaces bedOverride(String biome, Treatment t) {

        var m = new TreeMap<>(bedOverrides);
        if (t == null) {
            m.remove(biome);
        }
        else {
            m.put(biome, t);
        }

        return new WaterSurfaces(beds, banks, overrides, policies, m);
    }

    public Treatment bank(String biome) {

        return overrides.getOrDefault(biome, banks);
    }

    public WaterSurfaces beds(Treatment t) {

        return new WaterSurfaces(t, banks, overrides, policies, bedOverrides);
    }

    public WaterSurfaces banks(Treatment t) {

        return new WaterSurfaces(beds, t, overrides, policies, bedOverrides);
    }

    public WaterSurfaces override(String biome, Treatment t) {

        var m = new TreeMap<>(overrides);
        if (t == null) {
            m.remove(biome);
        }
        else {
            m.put(biome, t);
        }

        return new WaterSurfaces(beds, banks, m, policies, bedOverrides);
    }

    public Mode mode(String biome, boolean bed) {

        var p = policies.get(biome);
        if (p == null) {
            return Mode.AUTOMATIC;
        }
        else if (bed) {
            return p.beds();
        }
        else {
            return p.banks();
        }
    }

    public WaterSurfaces mode(String biome, boolean bed, Mode mode) {

        var old = policies.getOrDefault(biome, new Policy(null, null));
        var p = bed ? new Policy(mode, old.banks()) : new Policy(old.beds(), mode);
        var m = new TreeMap<>(policies);
        if (p.beds() == Mode.AUTOMATIC && p.banks() == Mode.AUTOMATIC) {
            m.remove(biome);
        }
        else {
            m.put(biome, p);
        }

        return new WaterSurfaces(beds, banks, overrides, m, bedOverrides);
    }

    public Treatment effective(String biome, boolean bed, boolean tagged) {

        var t = bed ? bed(biome) : bank(biome);
        return switch (mode(biome, bed)) {
            case PRESERVE -> t.enabled(false);
            case PAINT -> t.enabled(true);
            case AUTOMATIC -> tagged ? t.enabled(false) : t;
        };
    }

    public record BankShape(boolean continuous, double minWidth, double scale) {

        public BankShape {

            if (!Double.isFinite(minWidth) || minWidth < 1 || minWidth > 8 || !Double.isFinite(scale) || scale < 4 || scale > 128) {
                throw new IllegalArgumentException("Invalid bank shape");
            }
        }

        public static BankShape legacy() {

            return new BankShape(false, 3, 48);
        }
    }

    public record Treatment(boolean enabled, List<String> materials, List<Integer> weights, double scale,
                            double coverage, int depth, int reach, int height, double detailScale,
                            double detailStrength, BankShape bankShape) {

        public Treatment(boolean enabled, List<String> materials, List<Integer> weights, double scale, double coverage, int depth, int reach, int height) {

            this(enabled, materials, weights, scale, coverage, depth, reach, height, 8, 0);
        }

        public Treatment(boolean enabled, List<String> materials, List<Integer> weights, double scale, double coverage, int depth, int reach, int height, double detailScale, double detailStrength) {

            this(enabled, materials, weights, scale, coverage, depth, reach, height, detailScale, detailStrength, BankShape.legacy());
        }

        public Treatment {

            bankShape = bankShape == null ? BankShape.legacy() : bankShape;
            if (detailScale == 0) {
                detailScale = 8;
            }

            materials = List.copyOf(materials);
            materials.forEach(net.minecraft.resources.Identifier::parse);
            weights = List.copyOf(weights);
            if (materials.isEmpty() || materials.size() > 32 || weights.size() != materials.size() || !Double.isFinite(detailScale) || detailScale < 2 || detailScale > 64 || !Double.isFinite(detailStrength) || detailStrength < 0 || detailStrength > 1 || weights.stream().anyMatch(v -> v < 0 || v > 100) || weights.stream().mapToInt(v -> v).sum() == 0 || !Double.isFinite(scale) || scale < 4 || scale > 128 || !Double.isFinite(coverage) || coverage < 0 || coverage > 1 || depth < 1 || depth > 4 || reach < 1 || reach > 8 || height < 0 || height > 6) {
                throw new IllegalArgumentException("Invalid water surface treatment");
            }
        }

        public static Treatment bed() {

            return new Treatment(true, List.of("minecraft:gravel", "minecraft:clay", "minecraft:andesite"), List.of(70, 20, 10), 16, 1, 2, 3, 2);
        }

        public static Treatment bank() {

            return new Treatment(true, List.of("minecraft:gravel", "minecraft:tuff", "minecraft:stone"), List.of(80, 20, 0), 12, .75, 1, 3, 2);
        }

        public Treatment bankShape(BankShape v) {

            return new Treatment(enabled, materials, weights, scale, coverage, depth, reach, height, detailScale, detailStrength, v);
        }

        public static Treatment lushBank() {

            return new Treatment(true, List.of("minecraft:sand", "minecraft:grass_block"), List.of(20, 80), 50, 1, 1, 8, 3, 8, 0, new BankShape(true, 4, 48));
        }

        public Treatment enabled(boolean v) {

            return v == enabled ? this : new Treatment(v, materials, weights, scale, coverage, depth, reach, height, detailScale, detailStrength, bankShape);
        }

        public Treatment material(int i, String v) {

            var m = new ArrayList<>(materials);
            m.set(i, v);
            return new Treatment(enabled, m, weights, scale, coverage, depth, reach, height, detailScale, detailStrength, bankShape);
        }

        public Treatment weight(int i, int v) {

            var m = new ArrayList<>(weights);
            m.set(i, v);
            if (m.stream().mapToInt(n -> n).sum() == 0) {
                return this;
            }

            return new Treatment(enabled, materials, m, scale, coverage, depth, reach, height, detailScale, detailStrength, bankShape);
        }

        public Treatment add(String block) {

            if (materials.size() >= 32) {
                return this;
            }

            var m = new ArrayList<>(materials);
            var w = new ArrayList<>(weights);
            m.add(block);
            w.add(10);
            return new Treatment(enabled, m, w, scale, coverage, depth, reach, height, detailScale, detailStrength, bankShape);
        }

        public Treatment remove(int i) {

            if (materials.size() == 1) {
                return this;
            }

            var m = new ArrayList<>(materials);
            var w = new ArrayList<>(weights);
            m.remove(i);
            w.remove(i);
            if (w.stream().mapToInt(v -> v).sum() == 0) {
                w.set(0, 1);
            }

            return new Treatment(enabled, m, w, scale, coverage, depth, reach, height, detailScale, detailStrength, bankShape);
        }

        public double value(int optionIndex) {

            return switch (optionIndex) {
                case 0 -> scale;
                case 1 -> coverage;
                case 2 -> depth;
                case 3 -> reach;
                case 4 -> height;
                case 5 -> detailScale;
                default -> detailStrength;
            };
        }

        public Treatment with(int optionIndex, double value) {

            return new Treatment(enabled, materials, weights, optionIndex == 0 ? value : scale, optionIndex == 1 ? value : coverage, optionIndex == 2 ? (int) Math.round(value) : depth, optionIndex == 3 ? (int) Math.round(value) : reach, optionIndex == 4 ? (int) Math.round(value) : height, optionIndex == 5 ? value : detailScale, optionIndex == 6 ? value : detailStrength, bankShape);
        }
    }
}
