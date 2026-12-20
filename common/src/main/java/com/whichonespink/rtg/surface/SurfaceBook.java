package com.whichonespink.rtg.surface;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.water.WaterSurfaces;

/**
 * Stores per-biome ground mixes, base top and filler overrides, water treatments and snow choices.
 * It's the configured-feature payload read by SurfaceRuntime and is also embedded in authoring settings.
 *
 * <p>Mix lists retain their authored order, with at most 32 rules per biome. An absent mix or base override
 * leaves the existing surface available. Missing initial snowfall settings leave vanilla placement intact.
 * Collections are copied on construction, and edits return a new book. Rule IDs also contribute to mix noise
 * seeds, so changing an ID changes the pattern even when its controls stay the same.
 */
public record SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water, Map<String, Base> base,
                          Map<String, Boolean> steppedSnow,
                          Map<String, BiomeSurfaceSettings> features,
                          Map<String, InitialSnow> initialSnow,
                          Map<String, Map<String, SurfaceOverride>> variants,
                          PatchScale patchScale) implements FeatureConfiguration {

    public record PatchScale(double blocks, Map<String, Double> biomes) {

        public PatchScale {

            validate(blocks);
            biomes = biomes == null ? Map.of() : Map.copyOf(biomes);
            for (var entry : biomes.entrySet()) {
                Identifier.parse(entry.getKey());
                validate(entry.getValue());
            }
        }

        private static void validate(double value) {

            if (!Double.isFinite(value) || value < 1 || value > 1024) {
                throw new IllegalArgumentException("Regional surface patch scale must be between 1 and 1024 blocks");
            }
        }
    }

    public double patchScale(String biome) {

        return patchScale == null ? 32 : patchScale.biomes().getOrDefault(biome, patchScale.blocks());
    }


    public SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water, Map<String, Base> base,
                       Map<String, Boolean> steppedSnow, Map<String, BiomeSurfaceSettings> features,
                       Map<String, InitialSnow> initialSnow) {

        this(biomes, water, base, steppedSnow, features, initialSnow, null, null);
    }

    public Map<String, SurfaceOverride> variants(String biome) {

        return variants == null ? Map.of() : variants.getOrDefault(biome, Map.of());
    }

    public SurfaceBook variant(String biome, String id, SurfaceOverride value) {

        var all = new TreeMap<String, Map<String, SurfaceOverride>>();
        if (variants != null) {
            all.putAll(variants);
        }

        var entries = new TreeMap<>(variants(biome));
        if (value == null || value.isEmpty()) {
            entries.remove(id);
        }
        else {
            entries.put(id, value);
        }

        if (entries.isEmpty()) {
            all.remove(biome);
        }
        else {
            all.put(biome, entries);
        }

        return new SurfaceBook(biomes, water, base, steppedSnow, features, initialSnow, all, patchScale);
    }


    public static final Codec<SurfaceBook> CODEC = Codec.PASSTHROUGH.xmap(
        d -> RecipeBook.GSON.fromJson(d.convert(JsonOps.INSTANCE).getValue(), SurfaceBook.class),
        b -> new Dynamic<>(JsonOps.INSTANCE, RecipeBook.GSON.toJsonTree(b)));

    public SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water, Map<String, Base> base,
                       Map<String, Boolean> steppedSnow) {

        this(biomes, water, base, steppedSnow, null);
    }

    public SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water, Map<String, Base> base,
                       Map<String, Boolean> steppedSnow, Map<String, BiomeSurfaceSettings> features) {

        this(biomes, water, base, steppedSnow, features, Map.of());
    }

    public InitialSnow initialSnow(String biome) {

        return initialSnow.getOrDefault(biome, InitialSnow.VANILLA);
    }

    public SurfaceBook initialSnow(String biome, InitialSnow value) {

        var copy = new TreeMap<>(initialSnow);
        copy.put(biome, value);
        return new SurfaceBook(biomes, water, base, steppedSnow, features, copy, variants, patchScale);
    }

    public BiomeSurfaceSettings features(String biome) {

        return features.getOrDefault(biome, BiomeSurfaceSettings.defaults());
    }

    public SurfaceBook features(String biome, BiomeSurfaceSettings value) {

        var copy = new TreeMap<>(features);
        copy.put(biome, value);
        return new SurfaceBook(biomes, water, base, steppedSnow, copy, initialSnow, variants, patchScale);
    }

    public SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water, Map<String, Base> base) {

        this(biomes, water, base, null);
    }

    public SurfaceBook(Map<String, List<Rule>> biomes, WaterSurfaces water) {

        this(biomes, water, Map.of());
    }

    public SurfaceBook(Map<String, List<Rule>> biomes) {

        this(biomes, WaterSurfaces.disabled());
    }

    public SurfaceBook {

        // Omit the optional section in books that have never customised a variant.
        if (variants == null || variants.isEmpty()) {
            variants = null;
        }
        else {
            var saved = new TreeMap<String, Map<String, SurfaceOverride>>();
            for (var entry : variants.entrySet()) {
                Identifier.parse(entry.getKey());
                for (String id : entry.getValue().keySet()) {
                    Identifier.parse(id);
                }

                saved.put(entry.getKey(), Map.copyOf(entry.getValue()));
            }

            variants = Map.copyOf(saved);
        }

        initialSnow = initialSnow == null ? Map.of() : Map.copyOf(initialSnow);
        for (String key : initialSnow.keySet()) {
            Identifier.parse(key);
        }

        features = features == null ? Map.of() : Map.copyOf(features);
        for (String key : features.keySet()) {
            Identifier.parse(key);
        }

        steppedSnow = steppedSnow == null ? Map.of() : Map.copyOf(steppedSnow);
        for (String k : steppedSnow.keySet()) {
            Identifier.parse(k);
        }

        base = base == null ? Map.of() : Map.copyOf(base);
        for (String k : base.keySet()) {
            Identifier.parse(k);
        }

        water = water == null ? WaterSurfaces.disabled() : water;
        var copy = new TreeMap<String, List<Rule>>();
        if (biomes != null) {
            biomes.forEach((k, v) -> {
                Identifier.parse(k);
                if (v.size() > 32) {
                    throw new IllegalArgumentException("Too many surface rules");
                }

                copy.put(k, List.copyOf(v));
            });
        }

        biomes = Map.copyOf(copy);
    }

    public static SurfaceBook empty() {

        return new SurfaceBook(Map.of());
    }

    public List<Rule> rules(String biome) {

        return biomes.getOrDefault(biome, List.of());
    }

    // Stored edits remain available to Workbench while Inherit is selected.
    public List<Rule> activeRules(String biome) {

        var settings = features.get(biome);
        if (settings == null || settings.treatment().mode() == TerrestrialSurface.Mode.INHERIT) {
            return List.of();
        }

        return rules(biome);
    }

    public boolean hasActiveBase(String biome) {

        var settings = features.get(biome);
        return settings != null && settings.treatment().mode() == TerrestrialSurface.Mode.REPLACE
            && base.containsKey(biome);
    }

    public SurfaceBook with(String biome, List<Rule> rules) {

        var m = new TreeMap<>(biomes);
        m.put(biome, rules);
        return new SurfaceBook(m, water, base, steppedSnow, features, initialSnow, variants, patchScale);
    }

    public SurfaceBook water(WaterSurfaces v) {

        return new SurfaceBook(biomes, v, base, steppedSnow, features, initialSnow, variants, patchScale);
    }

    public Base base(String biome) {

        return base.getOrDefault(biome, Base.inherit());
    }

    public SurfaceBook base(String biome, Base value) {

        var m = new TreeMap<>(base);
        if (value.equals(Base.inherit())) {
            m.remove(biome);
        }
        else {
            m.put(biome, value);
        }

        return new SurfaceBook(biomes, water, m, steppedSnow, features, initialSnow, variants, patchScale);
    }

    public boolean steppedSnow(String biome) {

        return steppedSnow.getOrDefault(biome, false);
    }

    public SurfaceBook steppedSnow(String biome, boolean enabled) {

        var m = new TreeMap<>(steppedSnow);
        m.put(biome, enabled);
        return new SurfaceBook(biomes, water, base, m, features, initialSnow, variants, patchScale);
    }

    public record Base(String top, String filler, int depth, Boolean mixesOnly) {

        public Base(String top, String filler, int depth) {

            this(top, filler, depth, null);
        }

        public boolean requiresMix() {

            return Boolean.TRUE.equals(mixesOnly);
        }

        public Base toggleMixesOnly() {

            return new Base(top, filler, depth, requiresMix() ? null : Boolean.TRUE);
        }

        public Base {

            top = top == null ? "" : top;
            filler = filler == null ? "" : filler;
            if (!top.isEmpty()) {
                Identifier.parse(top);
            }

            if (!filler.isEmpty()) {
                Identifier.parse(filler);
            }

            if (depth < -1 || depth > 16) {
                throw new IllegalArgumentException("Invalid filler depth");
            }
        }

        public static Base inherit() {

            return new Base("", "", -1);
        }

        public Base top(String v) {

            return new Base(v, filler, depth, mixesOnly);
        }

        public Base filler(String v) {

            return new Base(top, v, v.isEmpty() ? -1 : depth, mixesOnly);
        }

        public Base depth(int v) {

            return new Base(top, filler, v, mixesOnly);
        }
    }

    public enum Selection {BELOW, ABOVE, OUTSIDE}

    public record Rule(String id, boolean enabled, String block, List<String> ground, double scale, double detailScale,
                       double detailStrength, double low, double high, Selection selection, TerrainConditions terrain,
                       TerrestrialSurface.Options options, SurfacePalette palette) {

        public Rule(String id, boolean enabled, String block, List<String> ground, double scale, double detailScale,
                    double detailStrength, double low, double high, Selection selection, TerrainConditions terrain,
                    TerrestrialSurface.Options options) {

            this(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection, terrain,
                options, null);
        }

        public Rule palette(SurfacePalette value) {

            return new Rule(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection,
                terrain, options, value);
        }

        public String material(long seed, int x, int z) {

            return palette == null ? block : palette.choose(seed, id, block, x, z);
        }

        public Rule(String id, boolean enabled, String block, List<String> ground, double scale, double detailScale,
                    double detailStrength, double low, double high, Selection selection, TerrainConditions terrain) {

            this(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection, terrain, null);
        }

        public Rule options(TerrestrialSurface.Options value) {

            return new Rule(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection,
                terrain, value, palette);
        }

        public TerrestrialSurface.Target target() {

            return options == null ? TerrestrialSurface.Target.SELECTED : options.target();
        }

        public Rule(String id, boolean enabled, String block, List<String> ground, double scale, double detailScale,
                    double detailStrength, double low, double high, Selection selection) {

            this(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection, null);
        }

        public TerrainConditions conditions() {

            return terrain == null ? TerrainConditions.noise() : terrain;
        }

        public Rule terrain(TerrainConditions value) {

            if (TerrainConditions.noise().equals(value)) {
                value = null;
            }

            return new Rule(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, selection,
                value, options, palette);
        }

        public Rule duplicate() {

            return new Rule(UUID.randomUUID().toString(), enabled, block, ground, scale, detailScale,
                detailStrength, low, high, selection, terrain, options, palette);
        }

        public Rule {

            if (id == null || id.isBlank() || selection == null) {
                throw new IllegalArgumentException("Invalid surface rule");
            }

            Identifier.parse(block);
            ground = ground == null ? List.of() : List.copyOf(ground);
            for (String g : ground) {
                Identifier.parse(g);
            }

            if (ground.size() > 32 || !Double.isFinite(scale) || scale < 4 || scale > 256 || !Double.isFinite(
                detailScale) || detailScale < 2 || detailScale > 64 || !Double.isFinite(
                detailStrength) || detailStrength < 0 || detailStrength > 1 || !Double.isFinite(
                low) || !Double.isFinite(high) || low < -1 || high > 1 || low > high) {
                throw new IllegalArgumentException("Invalid surface noise");
            }
        }

        public static Rule forest() {

            return new Rule(UUID.randomUUID().toString(), true, "minecraft:podzol",
                List.of("minecraft:grass_block", "minecraft:dirt"), 12, 8, 0, -.4, .6, Selection.OUTSIDE);
        }

        public Rule enabled(boolean v) {

            return new Rule(id, v, block, ground, scale, detailScale, detailStrength, low, high, selection, terrain,
                options, palette);
        }

        public Rule block(String v) {

            return new Rule(id, enabled, v, ground, scale, detailScale, detailStrength, low, high, selection, terrain,
                options, palette);
        }

        public Rule ground(List<String> v) {

            return new Rule(id, enabled, block, v, scale, detailScale, detailStrength, low, high, selection, terrain,
                options, palette);
        }

        public Rule selection(Selection v) {

            return new Rule(id, enabled, block, ground, scale, detailScale, detailStrength, low, high, v, terrain,
                options, palette);
        }

        public Rule with(int optionIndex, double value) {

            double nextLow = low;
            double nextHigh = high;
            if (optionIndex == 3) {
                nextLow = value;
                nextHigh = Math.max(value, high);
            }
            else if (optionIndex == 4) {
                nextHigh = value;
                nextLow = Math.min(low, value);
            }

            return new Rule(id, enabled, block, ground, optionIndex == 0 ? value : scale,
                optionIndex == 1 ? value : detailScale, optionIndex == 2 ? value : detailStrength,
                nextLow, nextHigh, selection, terrain, options, palette);
        }
    }
}
