package com.whichonespink.rtg.biome;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import com.whichonespink.rtg.surface.biome.BiomeJitterHelper;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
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
import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.surface.RegionalPainter;
import com.whichonespink.rtg.surface.RegionalSurfaces;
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
    private volatile RegionalSurfaces regionalSurfaces;
    private volatile RegionalPainter regionalPainter;
    private RegionalSettings regionalSettings;
    private MarkerDefinitions.Settings markers = MarkerDefinitions.defaults();
    private long biomeManagerSeed;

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

    public RegionalPainter regionalPainter(long seed) {

        var settings = authoring;
        if (settings == null || settings.surface().ground().variants() == null) {
            return null;
        }

        var painter = regionalPainter;
        if (painter == null || painter.seed() != seed) {
            painter = new RegionalPainter(seed, settings.surface().ground(), settings.regions(), regionalSurfaces,
                regionalSettings, creation == null ? 1 : creation.biomeRegionSize());
            regionalPainter = painter;
        }

        return painter;
    }

    public RegionalSurfaces regionalSurfaces() {

        return regionalSurfaces;
    }

    public void bindAuthoring(GenerationSettings tuning) {

        bindAuthoring(tuning, RegionalSurfaces.compile(tuning.surface().ground(), tuning.regions()));
    }

    public void bindAuthoring(GenerationSettings tuning, RegionalSurfaces surfaces) {

        if (authoring != null) {
            throw new IllegalStateException("RTG authoring is already bound to this source");
        }

        regionalSettings = generationPolicies == null ? RegionalSettings.defaults() : generationPolicies.regionalBiomes();
        regionalSurfaces = Objects.requireNonNull(surfaces);
        authoring = Objects.requireNonNull(tuning);
    }


    public PlacementDefinitions placementDefinitions() {

        return definitions;
    }

    /**
     * Binds placement definitions once before level construction. Pack reloads can't replace the
     * rules on an already bound source.
     */
    public synchronized void bindPlacement(PlacementDefinitions definitions, HolderGetter<Biome> registry, long worldSeed) {

        if (definitionsBound) {
            throw new IllegalStateException("RTG placement definitions are already bound to this source");
        }

        this.definitions = Objects.requireNonNull(definitions);
        this.placement = new BiomePlacement(definitions, null);
        bindBiomes(registry);
        definitionsBound = true;
        this.biomeManagerSeed = BiomeManager.obfuscateSeed(worldSeed);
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

        var choice = placement.choose(sampler, x, y, z);
        if (!definitions.excluded(choice.biome())) {
            return choice;
        }

        if (choice.family().equals("V")) {

            // Reuse the column's cached terrain signals. No vertical scan or chunk access.
            choice = placement.choose(sampler, x, 320, z);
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
            this.regionalSurfaces = p.regionalSurfaces;
            this.regionalPainter = p.regionalPainter;
            this.regionalSettings = p.regionalSettings;
            this.creation = p.creation;
            this.addonCreation = p.addonCreation;
            this.forcedBiome = p.forcedBiome;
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

        // World presets can decode before the registry has bound the settings value.
        if (source instanceof RtgBiomeSource existing) {
            if (existing.settings == settings) {
                return existing;
            }

            return new RtgBiomeSource(existing, settings);
        }

        if (GenerationIdentity.rtg(settings)) {
            return new RtgBiomeSource(source, settings);
        }

        return source;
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

        return placement.connectedShore(sampler, x, z);
    }

    @Override
    public boolean rockyCoast(int x, int z, Climate.Sampler sampler) {

        var s = TerrainSignals.sample(sampler, x, z);
        return s.e() < -.12 || TerrainMasks.mask("mountains", s) > .25;
    }

    @Override
    public double lakeShoreStrength(int x, int z, Climate.Sampler sampler) {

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

        // Do not retain a pre-startup base biome after Biolith initializes its world state.
        if (BiolithBiomes.available() && !BiolithBiomes.ready()) {
            return BiomeIds.canonical(choice(sampler, bx, 128, bz).biome());
        }

        return surfaceBiomes.get(sampler, settings.value(), qx, qz,
            () -> BiomeIds.canonical(choice(sampler, bx, 128, bz).biome()));
    }

    /**
     * Fresh caches ensure a trace replays decisions even after ordinary sampling cached the answer.
     */
    public com.google.gson.JsonObject placementTrace(Climate.Sampler sampler, int x, int y, int z) {

        int bx = (x >> 2) << 2, bz = (z >> 2) << 2, by = (y >> 2) << 2;
        var trace = new PlacementTrace(bx, bz);
        var pipeline = new BiomePlacement(definitions, trace);
        trace.add("initial_choice", "choice", pipeline.chooseOriginal(sampler, bx, by, bz));
        var result = pipeline.choose(sampler, bx, by, bz);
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

    private Holder<Biome> getBlockNoiseBiome(int bx, int by, int bz, Climate.Sampler sampler) {

        var forced = forcedBiome;
        if (forced != null) {
            String id = forced.unwrapKey().orElseThrow().identifier().toString();
            if (definitions.excluded(id)) {
                return find(ResourceKey.create(Registries.BIOME, Identifier.parse(definitions.fallbackBiome())));
            }

            return forced;
        }

        var choice = choice(sampler, bx, by, bz);
        var biome = completeBiomes().biomes().get(choice.biome());
        if (biome == null) {
            throw new IllegalStateException("Unbound RTG placement output " + choice.biome());
        }

        return biome;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {

        if (!definitionsBound) {
            throw new IllegalStateException("Seed has not been bound at world startup");
        }

        return BiomeJitterHelper.sampleJittered(qx, qy, qz, biomeManagerSeed,
            (bx, by, bz) -> getBlockNoiseBiome(bx, by, bz, sampler));
    }
}
