package com.whichonespink.rtg.biome;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.BiomePlacement;
import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.biolith.BiolithBiomes;
import com.whichonespink.rtg.compat.wilderwild.WilderWildBiomes;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Connects Minecraft's biome queries to RTG's placement rules and world-bound biome holders.
 *
 * <p>The source wraps an existing BiomeSource and retains it as the fallback. A forced biome takes
 * priority. Otherwise the generator's erosion marker selects complete placement, the smaller profile
 * palette or the wrapped source. Complete placement delegates to BiomePlacement, applies biome exclusions
 * and resolves the resulting name through ResolvedBiomes.
 *
 * <p>Registry holders can still be unbound while presets decode, so construction doesn't resolve the
 * generator settings or every biome immediately. World startup binds the placement definitions and
 * registry holders before generation. Placement definitions can only be bound once, and binding them
 * also freezes creation choices and marker definitions. The authoring colour palette has a separate
 * live-update path.
 *
 * <p>Minecraft's getNoiseBiome queries use quart coordinates. The complete placement pipeline uses
 * block coordinates, so this boundary performs the conversion. Surface geography queries expose natural
 * placement separately from a forced biome, allowing surface rules to retain the underlying geography.
 *
 * <p>The possible-biome set must retain its stable order because it contributes to decoration seeds.
 * It must also refresh after binding rather than permanently caching the early fallback palette. Terrain
 * shape is sampled through geographic functions rather than calculated from the selected biome ID.
 */
public final class RtgBiomeSource extends BiomeSource implements com.whichonespink.rtg.surface.biome.SurfaceGeography {

    public static final MapCodec<RtgBiomeSource> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(
        i -> i.group(
                BiomeSource.CODEC.fieldOf("fallback").forGetter((RtgBiomeSource biomeSource) -> biomeSource.fallback),
                NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter((RtgBiomeSource s) -> s.settings),
                RegistryOps.<Biome, RtgBiomeSource>retrieveGetter(Registries.BIOME),
                CreationSettings.CODEC.optionalFieldOf("creation")
                    .forGetter(source -> Optional.ofNullable(source.creation)),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("addon_creation", Map.of())
                    .forGetter(RtgBiomeSource::addonCreation),
                Codec.STRING.optionalFieldOf("generation_choices").forGetter(RtgBiomeSource::encodedGeneration))
            .apply(i, RtgBiomeSource::new));
    private GenerationPolicies generationPolicies;
    private GenerationPolicies savedGeneration;

    public GenerationPolicies savedGeneration() {

        return savedGeneration;
    }

    public void savedGeneration(GenerationPolicies policies) {

        savedGeneration = Objects.requireNonNull(policies, "policies");
    }

    private Optional<String> encodedGeneration() {

        if (savedGeneration == null) {
            return Optional.empty();
        }

        return Optional.of(savedGeneration.toJson().toString());
    }


    public GenerationPolicies generationPolicies() {

        if (generationPolicies == null) {
            throw new IllegalStateException("Generation policies have not been bound at world startup");
        }

        return generationPolicies;
    }

    public void bindGenerationPolicies(GenerationPolicies policies) {

        if (generationPolicies != null || definitionsBound) {
            throw new IllegalStateException("Generation policies are frozen after world startup");
        }

        generationPolicies = Objects.requireNonNull(policies, "policies");
    }

    private CreationSettings creation;
    private Map<String, String> addonCreation = Map.of();

    public Map<String, String> addonCreation() {

        return addonCreation;
    }

    public void addonCreation(Map<String, String> values) {

        if (definitionsBound) {
            throw new IllegalStateException("Creation choices are frozen after world startup");
        }

        addonCreation = Map.copyOf(values);
    }


    public CreationSettings creation() {

        return creation;
    }

    public void creation(CreationSettings value) {

        if (definitionsBound) {
            throw new IllegalStateException("Creation choices are frozen after world startup");
        }

        creation = value;
    }

    private RtgBiomeSource(BiomeSource fallback, Holder<NoiseGeneratorSettings> settings,
                           HolderGetter<Biome> registry, Optional<CreationSettings> creation,
                           Map<String, String> addons, Optional<String> generation) {

        this(fallback, settings, registry);
        this.creation = creation.orElse(null);
        this.addonCreation = Map.copyOf(addons);
        if (generation.isPresent()) {
            try {
                savedGeneration = GenerationPolicies.fromJson(
                    JsonParser.parseString(generation.get()).getAsJsonObject());
            }
            catch (IOException exception) {
                throw new IllegalArgumentException("Invalid saved generation choices", exception);
            }
        }
    }

    private final BiomeSource fallback;
    private PlacementDefinitions definitions = PlacementDefinitions.baseline();
    private BiomePlacement placement = new BiomePlacement(definitions, null);
    private boolean definitionsBound;
    private volatile GenerationSettings authoring;
    private MarkerDefinitions.Settings markers = MarkerDefinitions.defaults();

    public MarkerDefinitions.Settings markers() {

        return markers;
    }

    public void bindMarkers(MarkerDefinitions.Settings settings) {

        if (definitionsBound) {
            throw new IllegalStateException("Marker definitions are frozen after world startup");
        }

        markers = Objects.requireNonNull(settings);
    }


    public GenerationSettings authoring() {

        return authoring;
    }

    /**
     * Updates the bound authoring palette without replacing the other generation settings.
     */
    public void authoringColours(BiomeColourSettings colours) {

        if (authoring == null) {
            throw new IllegalStateException("RTG authoring has not been bound");
        }

        authoring = authoring.withColours(colours);
    }

    public void bindAuthoring(GenerationSettings tuning) {

        if (authoring != null) {
            throw new IllegalStateException("RTG authoring is already bound to this source");
        }

        authoring = Objects.requireNonNull(tuning);
    }


    public PlacementDefinitions placementDefinitions() {

        return definitions;
    }

    /**
     * Binds placement definitions once before level construction. Pack reloads can't replace the
     * rules on an already bound source.
     */
    public synchronized void bindPlacement(PlacementDefinitions definitions, HolderGetter<Biome> registry) {

        if (definitionsBound) {
            throw new IllegalStateException("RTG placement definitions are already bound to this source");
        }

        this.definitions = Objects.requireNonNull(definitions);
        this.placement = new BiomePlacement(definitions, null);
        bindBiomes(registry);
        definitionsBound = true;
    }

    public BiomeChoice choice(Climate.Sampler sampler, int x, int y, int z) {

        var original = baseChoice(sampler, x, y, z);
        if (BiolithBiomes.ready()) {
            var holder = completeBiomes().biomes().get(original.biome());
            if (holder == null) {
                throw new IllegalStateException("Unbound RTG placement output " + original.biome());
            }

            var replacement = BiolithBiomes.replace(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                QuartPos.fromBlock(z), holder);
            if (replacement != holder) {
                String id = replacement.unwrapKey().orElseThrow().identifier().toString();
                // WW placement belongs to RTG; other mods keep their Biolith replacements.
                if (!WilderWildBiomes.owns(id) && !definitions.excluded(id)) {
                    return new BiomeChoice(id, original.family(), "Biolith replacement of " + original.biome());
                }
            }
        }

        return WilderWildBiomes.replace(sampler, x, z, original, definitions);
    }

    private BiomeChoice baseChoice(Climate.Sampler sampler, int x, int y, int z) {

        var choice = placement.choose(sampler, x, y, z, aridRegions());
        if (!definitions.excluded(choice.biome())) {
            return choice;
        }

        if (choice.family().equals("V")) {

            // Reuse the column's cached terrain signals. No vertical scan or chunk access.
            choice = placement.choose(sampler, x, 320, z, aridRegions());
            if (!definitions.excluded(choice.biome())) {
                return choice;
            }
        }

        return new BiomeChoice(definitions.fallbackBiome(), choice.family(), "Configured biome fallback");
    }

    private final Holder<NoiseGeneratorSettings> settings;

    private final ProfileBiomeSelection profiles = new ProfileBiomeSelection(this::find);

    public RtgBiomeSource(BiomeSource fallback, Holder<NoiseGeneratorSettings> settings) {

        this.fallback = fallback instanceof RtgBiomeSource biomeSource ? biomeSource.fallback : fallback;
        this.settings = settings;
        if (fallback instanceof RtgBiomeSource p) {
            this.registry = p.registry;
            this.definitions = p.definitions;
            this.authoring = p.authoring;
            this.creation = p.creation;
            this.placement = new BiomePlacement(definitions, null);
        }
    }

    public RtgBiomeSource(BiomeSource fallback, Holder<NoiseGeneratorSettings> settings,
                          HolderGetter<Biome> registry) {

        this(fallback, settings);
        this.registry = registry;
    }

    private Holder<Biome> find(ResourceKey<Biome> key) {

        if (registry != null) {
            return registry.getOrThrow(key);
        }

        return fallback.possibleBiomes().stream().filter(h -> h.is(key)).findFirst().orElseThrow(
            () -> new IllegalArgumentException("Unavailable RTG biome: " + key));
    }

    public static BiomeSource select(BiomeSource source, Holder<NoiseGeneratorSettings> settings) {

        var unwrapped = source instanceof RtgBiomeSource biomeSource ? biomeSource.fallback : source;

        // Registry holders can be unbound while world presets decode. Defer all value reads.
        boolean rtg = GenerationIdentity.rtg(settings);
        if (rtg || (settings.isBound() && active(
            settings.value())) || (source instanceof RtgBiomeSource p && p.forcedBiome != null)) {
            var result = new RtgBiomeSource(unwrapped, settings);
            if (source instanceof RtgBiomeSource p) {
                result.forcedBiome = p.forcedBiome;
                result.registry = p.registry;
                result.definitions = p.definitions;
                result.authoring = p.authoring;
                result.creation = p.creation;
                result.addonCreation = p.addonCreation;
                result.placement = new BiomePlacement(p.definitions, null);
            }

            return result;
        }

        return unwrapped;
    }

    public static boolean active(NoiseGeneratorSettings settings) {

        return BiomeSelectionMode.from(settings).active();
    }

    public static boolean complete(NoiseGeneratorSettings settings) {

        return BiomeSelectionMode.from(settings).complete();
    }

    /**
     * Selection mode paired with the settings object it describes. A different settings identity
     * requires a fresh mode lookup.
     */
    private record Modes(NoiseGeneratorSettings settings, BiomeSelectionMode selection) {

    }

    private volatile Modes modes;

    private BiomeSelectionMode modes() {

        var value = settings.value();
        var found = modes;
        if (found != null && found.settings() == value) {
            return found.selection();
        }

        // Lazy: registry holders may still be unbound during preset decoding.
        var refreshed = new Modes(value, BiomeSelectionMode.from(value));
        modes = refreshed;
        return refreshed.selection();
    }

    public boolean aridRegions() {

        return modes().arid();
    }

    public boolean complete() {

        return modes().complete();
    }

    public boolean active() {

        return modes().active();
    }

    private final com.whichonespink.rtg.surface.biome.SurfaceBiomeCache surfaceBiomes = new com.whichonespink.rtg.surface.biome.SurfaceBiomeCache();
    private volatile HolderGetter<Biome> registry;

    private volatile ResolvedBiomes resolvedBiomes;

    /**
     * Called before spawn preparation. Holders belong to this world, never a static registry.
     */
    public synchronized void bindBiomes(HolderGetter<Biome> registry) {

        this.registry = Objects.requireNonNull(registry);
        this.resolvedBiomes = ResolvedBiomes.resolve(fallback, registry, definitions);
    }

    private ResolvedBiomes completeBiomes() {

        var found = resolvedBiomes;
        if (found != null) {
            return found;
        }

        synchronized (this) {
            if (resolvedBiomes == null) {
                resolvedBiomes = ResolvedBiomes.resolve(fallback, registry, definitions);
            }

            return resolvedBiomes;
        }
    }

    private volatile Holder<Biome> forcedBiome;

    /**
     * Set on level load before generation, or on an isolated preview generator only.
     */
    public void applyWorldSettings(WorldLayoutSettings mode) {

        if (mode.singleBiome()) {
            forcedBiome = find(ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                net.minecraft.resources.Identifier.withDefaultNamespace(mode.biome())));
        }
        else {
            forcedBiome = null;
        }
    }

    @Override
    public double coastalSurfaceHeight(int x, int z, Climate.Sampler sampler) {

        return placement.surfaceHeight(sampler, x, z);
    }

    @Override
    public boolean connectedShore(int x, int z, Climate.Sampler sampler) {

        return complete() && placement.connectedShore(sampler, x, z);
    }

    @Override
    public boolean rockyCoast(int x, int z, Climate.Sampler sampler) {

        var s = TerrainSignals.sample(sampler, x, z);
        return s.e() < -.12 || TerrainMasks.mask("mountains", s) > .25;
    }

    @Override
    public double lakeShoreStrength(int x, int z, Climate.Sampler sampler) {

        if (!complete()) {
            return 0;
        }

        var s = TerrainSignals.sample(sampler, x, z);
        return ProfileSignals.smooth(.04, .4, TerrainMasks.lakeStrength(s))
            * (1 - ProfileSignals.smooth(.05, .35, TerrainMasks.mask("rivers", s)));
    }

    @Override
    public boolean forcedSurfaceBiome() {

        return forcedBiome != null;
    }

    @Override
    public int naturalSurfaceBiomeCellSize() {

        return 4;
    }

    @Override
    public String naturalSurfaceBiome(int x, int z, Climate.Sampler sampler) {

        int qx = QuartPos.fromBlock(x), qz = QuartPos.fromBlock(z), bx = QuartPos.toBlock(qx), bz = QuartPos.toBlock(
            qz);
        if (complete()) {
            // Do not retain a pre-startup base biome after Biolith initializes its world state.
            if (BiolithBiomes.available() && !BiolithBiomes.ready()) {
                return BiomeIds.canonical(choice(sampler, bx, 128, bz).biome());
            }

            return surfaceBiomes.get(sampler, settings.value(), qx, qz,
                () -> BiomeIds.canonical(choice(sampler, bx, 128, bz).biome()));
        }

        return fallback.getNoiseBiome(qx, 32, qz, sampler).unwrapKey().orElseThrow().identifier().toString();
    }

    /**
     * Fresh caches ensure a trace replays decisions even after ordinary sampling cached the answer.
     */
    public com.google.gson.JsonObject placementTrace(Climate.Sampler sampler, int x, int y, int z) {

        int bx = (x >> 2) << 2, bz = (z >> 2) << 2, by = (y >> 2) << 2;
        var trace = new PlacementTrace(bx, bz);
        var pipeline = new BiomePlacement(definitions, trace);
        trace.add("initial_choice", "choice", pipeline.chooseOriginal(sampler, bx, by, bz, aridRegions()));
        var result = pipeline.choose(sampler, bx, by, bz, aridRegions());
        var report = trace.finish(result);
        if (BiolithBiomes.ready()) {
            report.addProperty("biolith_biome", choice(sampler, bx, by, bz).biome());
        }

        report.addProperty("quart_block_y", by);
        report.addProperty("placement_definition_fingerprint", definitions.fingerprint());
        report.addProperty("forced_biome", forcedBiome());
        report.addProperty("note",
            "Natural placement replay; forced biome, when present, overrides this result. Loaded block biomes may differ at native biome boundaries or in older chunks.");
        return report;
    }

    public String forcedBiome() {

        return forcedBiome == null ? null : forcedBiome.unwrapKey().orElseThrow().identifier().toString();
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {

        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {

        // During preset decoding registry holders may be unbound. Do not resolve their values.
        return registry == null && resolvedBiomes == null ? fallback.possibleBiomes().stream() : completeBiomes().possible().stream();
    }

    @Override
    public java.util.Set<Holder<Biome>> possibleBiomes() {

        // Avoid the base class memoising the pre-binding fallback palette forever.
        var found = resolvedBiomes;
        if (found == null && registry == null) {
            return fallback.possibleBiomes();
        }

        return completeBiomes().possible();
    }

    private static final AtomicBoolean RINGS_LOGGED = new AtomicBoolean();
    private static final ThreadLocal<ColumnCache> COLUMNS = ThreadLocal.withInitial(ColumnCache::new);

    /**
     * Stronghold setup submits one search per ring, then the spawn chunk waits until every ring returns.
     * Each search would otherwise run placement across a wide square before the first chunk can generate.
     * The ring centre is the position vanilla already uses when that square has no preferred biome.
     */
    @Override
    public Pair<BlockPos, Holder<Biome>> findBiomeHorizontal(int x, int y, int z, int searchRadius,
                                                             Predicate<Holder<Biome>> allowed, RandomSource random,
                                                             Climate.Sampler sampler) {

        if (RINGS_LOGGED.compareAndSet(false, true)) {
            Rtg.LOGGER.info("Stronghold rings keep their geometric centres so the spawn chunk can generate");
        }

        return null;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {

        var forced = forcedBiome;
        if (forced != null) {
            String id = forced.unwrapKey().orElseThrow().identifier().toString();
            if (definitions.excluded(id)) {
                return find(ResourceKey.create(Registries.BIOME, Identifier.parse(definitions.fallbackBiome())));
            }

            return forced;
        }

        if (!active()) {
            return fallback.getNoiseBiome(x, y, z, sampler);
        }

        if (complete()) {
            return placedColumn(sampler, QuartPos.toBlock(x), QuartPos.toBlock(y), QuartPos.toBlock(z));
        }

        return profiles.choose(fallback, x, y, z, sampler);
    }

    /**
     * Chunk biome fill asks for every quart of a column, and most of those heights share one result.
     * Cave depth, the deep-dark cutoff and the river-passage window are the heights that can differ.
     * Biolith and Wilder Wild cave replacements also follow the exact height, so they stay uncached.
     */
    private Holder<Biome> placedColumn(Climate.Sampler sampler, int x, int y, int z) {

        if (BiolithBiomes.ready() || WilderWildBiomes.cavesEnabled()) {
            return placedBiome(sampler, x, y, z);
        }

        var cache = COLUMNS.get();
        if (cache.sampler != sampler) {
            cache.sampler = sampler;
            cache.columns.clear();
        }

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var column = cache.columns.get(key);
        if (column == null) {
            if (cache.columns.size() >= 64) {
                cache.columns.clear();
            }

            int sea = settings.value().seaLevel();
            var routing = RiverRouting.find(sampler.weirdness());
            boolean passage = routing != null && routing.passage().minValue() < 0;
            column = new Column(placement.surfaceHeight(sampler, x, z), passage, sea);
            cache.columns.put(key, column);
        }

        if (column.passage && y > column.sea - 8 && y < column.sea + RiverPassageDensity.MAXIMUM_CLEARANCE) {
            int index = y - (column.sea - 7);
            var saved = column.passageBiomes[index];
            if (saved != null) {
                return saved;
            }

            var biome = placedBiome(sampler, x, y, z);
            column.passageBiomes[index] = biome;
            return biome;
        }

        boolean cave = y < column.height - 40 && y < 64;
        if (cave && y < -20) {
            if (column.deep == null) {
                column.deep = placedBiome(sampler, x, y, z);
            }

            return column.deep;
        }

        if (cave) {
            if (column.covered == null) {
                column.covered = placedBiome(sampler, x, y, z);
            }

            return column.covered;
        }

        if (column.surface == null) {
            column.surface = placedBiome(sampler, x, y, z);
        }

        return column.surface;
    }

    private Holder<Biome> placedBiome(Climate.Sampler sampler, int x, int y, int z) {

        var choice = choice(sampler, x, y, z);
        var biome = completeBiomes().biomes().get(choice.biome());
        if (biome == null) {
            throw new IllegalStateException("Unbound RTG placement output " + choice.biome());
        }

        return biome;
    }

    private static final class ColumnCache {

        private Climate.Sampler sampler;
        private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    }

    private static final class Column {

        private final double height;
        private final boolean passage;
        private final int sea;
        private final Holder<Biome>[] passageBiomes;
        private Holder<Biome> surface;
        private Holder<Biome> covered;
        private Holder<Biome> deep;

        @SuppressWarnings("unchecked")
        private Column(double height, boolean passage, int sea) {

            this.height = height;
            this.passage = passage;
            this.sea = sea;
            passageBiomes = passage
                ? (Holder<Biome>[]) new Holder[RiverPassageDensity.MAXIMUM_CLEARANCE + 7]
                : null;
        }
    }
}
