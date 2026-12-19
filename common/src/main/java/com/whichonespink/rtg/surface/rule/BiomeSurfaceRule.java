package com.whichonespink.rtg.surface.rule;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.RegionalPainter;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceMaterial;
import com.whichonespink.rtg.surface.TerrestrialColumn;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Delegates untouched biomes and selects one terrestrial treatment per connected surface column.
 */
public record BiomeSurfaceRule(int seaLevel, Settings book, SurfaceRules.RuleSource normal)
    implements SurfaceRules.RuleSource {

    public static final MapCodec<BiomeSurfaceRule> CODEC = RecordCodecBuilder.mapCodec(BiomeSurfaceRule::fields);

    private static App<RecordCodecBuilder.Mu<BiomeSurfaceRule>, BiomeSurfaceRule> fields(
        RecordCodecBuilder.Instance<BiomeSurfaceRule> instance) {

        return instance.group(
            Codec.INT.fieldOf("sea_level").forGetter(BiomeSurfaceRule::seaLevel),
            Settings.CODEC.fieldOf("settings").forGetter(BiomeSurfaceRule::book),
            SurfaceRules.RuleSource.CODEC.fieldOf("normal").forGetter(BiomeSurfaceRule::normal)
        ).apply(instance, BiomeSurfaceRule::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("biome_surface"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var delegate = normal.apply(context);
        var painter = SurfaceMaterial.REGION.get() instanceof WorldGenLevel world ? RegionalPainter.forWorld(
            world) : null;

        return new SurfaceRules.SurfaceRule() {

            private RegionalPainter.Field field;
            private TerrestrialColumn column;
            private SurfaceBook.Base base;
            private List<SurfaceBook.Rule> mixes;
            private ResourceKey<Biome> lastBiome;
            private BiomeSurfaceSettings features;
            private Map<BiomeSurfaceSettings, BlockState[]> beds;
            private BlockState[] layers;
            private int lastX;
            private int lastZ;

            private BlockState[] layersFor() {

                if (!features.strata().enabled() || !features.compilesGroundMixes()) {
                    return null;
                }

                // Resolve only the strata encountered in this chunk.
                if (beds == null) {
                    beds = new IdentityHashMap<>();
                }

                var layersForBiome = beds.get(features);
                if (layersForBiome == null) {
                    layersForBiome = features.strata().beds();
                    beds.put(features, layersForBiome);
                }

                return layersForBiome;
            }

            @Override
            public BlockState tryApply(int x, int y, int z) {

                // A cave can change the biome part-way down a column.
                var biome = access.rtg$biome().unwrapKey().orElseThrow();
                boolean changed = biome != lastBiome;
                if (changed) {
                    lastBiome = biome;
                    String id = biome.identifier().toString();
                    field = painter == null ? null : painter.field(id);
                    features = book.features().get(id);
                    if (features != null && field == null) {
                        base = book.base(id);
                        mixes = book.mixes().getOrDefault(id, List.of());
                        layers = layersFor();
                    }
                }

                if (field != null && (changed || x != lastX || z != lastZ)) {
                    var selected = field.select(x, z);
                    features = selected.treatment().features();
                    base = selected.treatment().base();
                    mixes = selected.ground();
                    layers = layersFor();
                    changed = true;
                    lastX = x;
                    lastZ = z;
                }

                var state = delegate.tryApply(x, y, z);
                if (features == null || !features.usesSurfaceRule()) {
                    return state;
                }

                if (column == null) {
                    column = new TerrestrialColumn(access, seaLevel);
                    changed = true;
                }

                if (changed || x != lastX || z != lastZ) {
                    lastX = x;
                    lastZ = z;
                    column.begin(x, z, y, features, base, mixes, state);
                }

                return column.paint(y, features, layers, state);
            }
        };
    }

    public record Settings(Map<String, BiomeSurfaceSettings> features, Map<String, SurfaceBook.Base> bases,
                           Map<String, List<SurfaceBook.Rule>> mixes) {

        public Settings(Map<String, BiomeSurfaceSettings> features, Map<String, SurfaceBook.Base> bases) {

            this(features, bases, Map.of());
        }

        public static final Codec<Settings> CODEC = Codec.PASSTHROUGH.xmap(Settings::decode, Settings::encode);

        public Settings {

            features = Map.copyOf(features);
            bases = Map.copyOf(bases);
            mixes = new SurfaceBook(mixes).biomes();
        }

        public SurfaceBook.Base base(String biome) {

            var base = bases.get(biome);
            return base != null ? base : SurfaceBook.Base.inherit();
        }

        private static Settings decode(Dynamic<?> value) {

            return RecipeBook.GSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), Settings.class);
        }

        private static Dynamic<?> encode(Settings value) {

            return new Dynamic<>(JsonOps.INSTANCE, RecipeBook.GSON.toJsonTree(value));
        }
    }

    public static JsonElement route(JsonElement normal, int sea, SurfaceBook book) {

        var active = new TreeMap<String, BiomeSurfaceSettings>();
        var bases = new TreeMap<String, SurfaceBook.Base>();
        var mixes = new TreeMap<String, List<SurfaceBook.Rule>>();
        for (var entry : book.features().entrySet()) {
            String id = entry.getKey();
            var features = entry.getValue();
            var treatment = features.treatment();
            if (treatment.mode() == Mode.EXTEND && (features.cover().enabled() || features.strata().enabled()
                || treatment.snow().line().enabled() || !treatment.rock().base().isEmpty())) {
                Rtg.LOGGER.warn("Extend preserves native cover, strata, snow and base rock in {}", id);
            }

            if (features.usesSurfaceRule()) {
                active.put(id, features);
                bases.put(id, book.base(id));
                if (features.compilesGroundMixes()) {
                    mixes.put(id, book.rules(id));
                }
            }
        }

        if (active.isEmpty()) {
            return normal;
        }

        var payload = new Settings(active, bases, mixes);
        var result = new JsonObject();
        result.addProperty("type", "rtg:biome_surface");
        result.addProperty("sea_level", sea);
        result.add("settings", RecipeBook.GSON.toJsonTree(payload));
        result.add("normal", normal);
        return result;
    }
}
