package com.whichonespink.rtg.surface.rule;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceColumns;
import com.whichonespink.rtg.surface.SurfaceMaterial;
import com.whichonespink.rtg.surface.TerrestrialColumn;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Delegates untouched biomes and selects one terrestrial treatment per connected surface column.
 */
public record BiomeSurfaceRule(int seaLevel, Settings book, SurfaceRules.RuleSource normal,
                               Optional<SurfaceRules.RuleSource> fallback)
    implements SurfaceRules.RuleSource {

    public BiomeSurfaceRule(int seaLevel, Settings book, SurfaceRules.RuleSource normal) {

        this(seaLevel, book, normal, Optional.empty());
    }

    public static final MapCodec<BiomeSurfaceRule> CODEC = RecordCodecBuilder.mapCodec(BiomeSurfaceRule::fields);

    private static App<RecordCodecBuilder.Mu<BiomeSurfaceRule>, BiomeSurfaceRule> fields(
        RecordCodecBuilder.Instance<BiomeSurfaceRule> instance) {

        return instance.group(
            Codec.INT.fieldOf("sea_level").forGetter(BiomeSurfaceRule::seaLevel),
            Settings.CODEC.fieldOf("settings").forGetter(BiomeSurfaceRule::book),
            SurfaceRules.RuleSource.CODEC.fieldOf("normal").forGetter(BiomeSurfaceRule::normal),
            SurfaceRules.RuleSource.CODEC.optionalFieldOf("fallback").forGetter(BiomeSurfaceRule::fallback)
        ).apply(instance, BiomeSurfaceRule::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("biome_surface"), CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("surface_material"), SurfaceMaterialRule.CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var chunk = access.rtg$chunk();
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        var delegate = normal.apply(context);
        var other = fallback.isPresent() ? fallback.get().apply(context) : delegate;

        return new SurfaceRules.SurfaceRule() {

            private final BlockPos.MutableBlockPos bedPos = new BlockPos.MutableBlockPos();
            private SurfaceColumns columns;
            private TerrestrialColumn column;
            private SurfaceBook.Base base;
            private List<SurfaceBook.Rule> mixes;
            private ResourceKey<Biome> lastBiome;
            private BiomeSurfaceSettings features;
            private Map<String, BlockState[]> beds;
            private BlockState[] layers;
            private int baseDepth;
            private int lastX;
            private int lastZ;
            private boolean exposed;
            private int offset;

            private BlockState[] layersFor(String id) {

                var treatment = features.treatment();
                if (!features.strata().enabled() || treatment != null && treatment.mode() != Mode.REPLACE) {
                    return null;
                }

                // Resolve only the strata encountered in this chunk.
                if (beds == null) {
                    beds = new TreeMap<>();
                }

                var layersForBiome = beds.get(id);
                if (layersForBiome == null) {
                    layersForBiome = features.strata().beds();
                    beds.put(id, layersForBiome);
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
                    features = book.features().get(id);
                    if (features != null) {
                        base = book.base(id);
                        baseDepth = base.depth();
                        if (book.mixes() != null) {
                            mixes = book.mixes().getOrDefault(id, List.of());
                        }
                        else {
                            mixes = List.of();
                        }

                        layers = layersFor(id);
                    }
                }

                if (features != null && features.treatment() != null) {
                    var state = delegate.tryApply(x, y, z);
                    var treatment = features.treatment();
                    if (treatment.mode() == Mode.INHERIT
                        || treatment.mode() == Mode.EXTEND && !treatment.rock().enabled()) {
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

                if (features == null || !features.cover().enabled() && !features.strata().enabled()) {
                    return other.tryApply(x, y, z);
                }

                if (columns == null) {
                    columns = new SurfaceColumns(chunk, noise, access.rtg$random().sampler());
                }

                if (changed || x != lastX || z != lastZ) {
                    lastX = x;
                    lastZ = z;
                    exposed = columns.exposed(features.cover(), x, z, seaLevel);
                    var strata = features.strata();
                    offset = 0;
                    if (strata.enabled() && strata.strength() != 0) {
                        offset = (int) Math.round(strata.strength()
                            * noise.getValue(x / strata.scale(), 0, z / strata.scale()));
                    }
                }

                // Do not extend hillside cover decisions onto detached underground cave floors.
                int top = columns.top(x, z);
                boolean connected = access.rtg$stoneDepthAbove() == top - y + 1;
                int depth = baseDepth;
                if (depth < 0) {
                    depth = access.rtg$surfaceDepth();
                }

                boolean covered = !connected || !exposed;
                if (covered && access.rtg$stoneDepthAbove() <= depth + 1) {
                    return delegate.tryApply(x, y, z);
                }

                var normalState = delegate.tryApply(x, y, z);
                if (normalState != null && normalState.is(Blocks.BEDROCK)) {
                    return normalState;
                }

                if (features.strata().enabled() && features.strata().heights().contains(y, seaLevel)) {
                    var bed = layers[Math.floorMod(y + offset, layers.length)];
                    if (SurfaceMaterial.supported(bed, chunk, bedPos.set(x, y, z), SurfaceMaterial.REGION.get())) {
                        return bed;
                    }

                    return normalState;
                }

                if (!covered && access.rtg$stoneDepthAbove() <= depth + 1) {
                    // Keep the generated substrate, including deepslate and data-pack stone replacements.
                    return chunk.getBlockState(new BlockPos(x, y, z));
                }

                return normalState;
            }
        };
    }

    public record Settings(Map<String, BiomeSurfaceSettings> features, Map<String, SurfaceBook.Base> bases,
                           Map<String, List<SurfaceBook.Rule>> mixes) {

        public Settings(Map<String, BiomeSurfaceSettings> features, Map<String, SurfaceBook.Base> bases) {

            this(features, bases, null);
        }

        public static final Codec<Settings> CODEC = Codec.PASSTHROUGH.xmap(Settings::decode, Settings::encode);

        public Settings {

            features = Map.copyOf(features);
            bases = Map.copyOf(bases);
            if (mixes != null) {
                mixes = new SurfaceBook(mixes).biomes();
            }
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

    public static JsonElement wrap(JsonElement normal, int sea, SurfaceBook book) {

        if (book.features().isEmpty()) {
            return normal;
        }

        var bases = new TreeMap<String, SurfaceBook.Base>();
        for (String biome : book.features().keySet()) {
            bases.put(biome, book.base(biome));
        }

        var mixes = new TreeMap<String, List<SurfaceBook.Rule>>();
        for (var entry : book.features().entrySet()) {
            var treatment = entry.getValue().treatment();
            if (treatment != null && treatment.mode() == Mode.REPLACE) {
                mixes.put(entry.getKey(), book.rules(entry.getKey()));
            }
        }

        var payload = new Settings(book.features(), bases, mixes.isEmpty() ? null : mixes);
        var result = new JsonObject();
        result.addProperty("type", "rtg:biome_surface");
        result.addProperty("sea_level", sea);
        result.add("settings", RecipeBook.GSON.toJsonTree(payload));
        result.add("normal", normal);
        return result;
    }

    // Separate branches prevent a null native result from falling through to a legacy override.
    public static JsonElement route(JsonElement original, JsonElement legacy, int sea, SurfaceBook book) {

        var active = new TreeMap<String, BiomeSurfaceSettings>();
        for (var entry : book.features().entrySet()) {
            if (entry.getValue().treatment() != null) {
                var f = entry.getValue();
                var t = f.treatment();
                if (t.mode() == Mode.EXTEND && (f.cover().enabled() || f.strata().enabled()
                    || t.snow().line().enabled() || !t.rock().base().isEmpty())) {
                    Rtg.LOGGER.warn("Extend preserves native cover, strata, snow and base rock in {}", entry.getKey());
                }

                active.put(entry.getKey(), f);
            }
        }

        if (active.isEmpty()) {
            return legacy;
        }

        var scoped = new SurfaceBook(book.biomes(), null, book.base(), null, active);
        var result = wrap(original, sea, scoped).getAsJsonObject();
        result.add("fallback", legacy);
        return result;
    }
}
