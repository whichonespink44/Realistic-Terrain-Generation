package com.whichonespink.rtg.definition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.api.definition.DefinitionSink;
import com.whichonespink.rtg.api.definition.DefinitionValidator;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.api.definition.WorldDefinitionContributor;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.colour.GrassColourBook;
import com.whichonespink.rtg.biome.colour.GrassColourRuntime;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.terrablender.TerraBlenderSurfaces;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.noise.ResolvedNoiseSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsBaseline;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgContributors;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.region.RegionalRegistry;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.surface.mixin.SurfaceRuleSettingsAccessor;

/**
 * Resolves and binds startup definitions for each distinct RTG biome source in a server.
 *
 * <p>Java contributors run first, followed by data-pack layers from lowest to highest pack priority.
 * DefinitionResolver validates each transaction before accepting it. Non-Overworld sources receive placement
 * definitions, while the Overworld also resolves authored terrain, surfaces, decoration, colours, markers
 * and native feature attachments.
 *
 * <p>The resolved settings are installed before generation starts. This isn't a reload listener, so data-pack
 * reloads don't replace a running world's bound placement graph.
 */
public final class WorldDefinitions {

    private record Layer(int priority, Identifier id, Resource resource) {

        String source() {

            return resource.sourcePackId() + "/" + id;
        }
    }

    private record PlacementValidator(HolderGetter<Biome> biomes, boolean authoring)
        implements DefinitionValidator {

        @Override
        public void validate(DefinitionView view) {

            for (var key : view.keys()) {
                boolean authoringType = AuthoringDefinitions.supported(key) || MarkerDefinitions.KEY.equals(key)
                    || NativeFeatureDefinitions.KEY.equals(key);
                if (!key.type().equals("rtg:placement") && !(authoring && authoringType)) {
                    throw new IllegalArgumentException("Unsupported definition type " + key.type());
                }
            }

            PlacementDefinitions.compile(view).bind(this::find);
        }

        private Object find(String id) {

            return biomes.get(ResourceKey.create(Registries.BIOME, Identifier.parse(id))).orElse(null);
        }
    }

    public static void bind(MinecraftServer server) {

        var seen = Collections.newSetFromMap(new IdentityHashMap<RtgBiomeSource, Boolean>());
        var biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
        var providers = contributors();
        for (var stem : server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM)) {
            if (!(stem.generator() instanceof NoiseBasedChunkGenerator generator)
                || !(generator.getBiomeSource() instanceof RtgBiomeSource source) || !seen.add(source)) {
                continue;
            }

            long worldseed = server.getWorldGenSettings().options().seed();
            if (stem != server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM)
                .getValue(LevelStem.OVERWORLD)) {
                source.bindGenerationPolicies(GenerationPolicies.fromDefaults(WorldgenConfig.current()));
                var result = resolve(server.getResourceManager(), biomes, providers);
                source.bindPlacement(PlacementDefinitions.compile(result.definitions()), biomes, worldseed);
                continue;
            }

            try {
                var savedGeneration = WorldGenerationFile.load(server.getWorldPath(LevelResource.ROOT),
                    source.savedGeneration() == null ? GenerationPolicies.fromDefaults(WorldgenConfig.current())
                        : source.savedGeneration());
                source.bindGenerationPolicies(savedGeneration.policies());
                source.savedGeneration(savedGeneration.policies());
                var baseline = WorldSettingsBaseline.baseline(server, generator);
                var features = server.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE);
                var regional = features.get(GenerationIdentity.key(generator, RegionalRegistry.KEY));
                if (regional.isPresent() && regional.get().value().config() instanceof RegionalBook regions) {
                    baseline = baseline.withRegions(regions);
                }

                var decoration = features.get(GenerationIdentity.key(generator,
                    RecipeRegistry.KEY));
                if (decoration.isPresent() && decoration.get().value().config()
                    instanceof RecipeBook recipes) {
                    baseline = baseline.withDecorations(recipes);
                }

                var surface = features.get(GenerationIdentity.key(generator,
                    SurfaceRuntime.KEY));
                if (surface.isPresent() && surface.get().value().config()
                    instanceof SurfaceBook ground) {
                    baseline = baseline.withSurface(baseline.surface().ground(ground));
                }

                if (!RtgPlatform.isModLoaded("rtg_workbench") || server.isDedicatedServer()) {
                    var grass = features.get(GenerationIdentity.key(generator,
                        GrassColourRuntime.KEY));
                    var book = GrassColourBook.empty();
                    if (grass.isPresent() && grass.get().value().config()
                        instanceof GrassColourBook configured) {
                        book = configured;
                    }

                    baseline = baseline.withColours(baseline.colours().grassVariation(book));
                }

                var authoring = new AuthoringDefinitions(baseline, server.registryAccess(),
                    WorldSettingsBaseline.needsCreationCompilation(server, generator, baseline.world())
                        || WorldAddonSettings.hasSavedChoices(server.getWorldPath(LevelResource.ROOT)),
                    savedGeneration.policies().features().protectSurfaceFromCarvers());
                var documents = new TreeMap<>(PlacementDefinitions.baseline().documents());
                documents.putAll(authoring.documents());
                documents.putAll(MarkerDefinitions.documents());
                documents.putAll(NativeFeatureDefinitions.documents());
                var nativeFeatures = new NativeFeatureDefinitions(server.registryAccess(),
                    generator::getBiomeGenerationSettings);
                var resolver = new DefinitionResolver(documents,
                    List.of(new PlacementValidator(biomes, true), authoring, new MarkerDefinitions(), nativeFeatures));
                var worldProviders = new TreeMap<>(providers);
                var capturedChoices = new TreeMap<>(source.addonCreation());
                for (var entry : RtgContributors.discover("rtg-world-definitions", WorldDefinitionContributor.class)) {
                    var contributor = entry.getEntrypoint();
                    var choices = WorldAddonSettings.load(server.getWorldPath(LevelResource.ROOT), entry.providerId(),
                        !server.getWorldData().overworldData().isInitialized(), source.addonCreation(),
                        contributor::creationDefaults);
                    if (choices != null) {
                        capturedChoices.put(entry.providerId(), choices.toString());
                        String id = entry.providerId() + ":world_definitions";
                        if (worldProviders.putIfAbsent(id, new WorldContribution(contributor, choices,
                            new DefinitionSnapshot(documents))) != null) {
                            throw new IllegalArgumentException("Multiple world definition contributors for " + id);
                        }
                    }
                }

                source.addonCreation(capturedChoices);
                var result = resolve(server.getResourceManager(), worldProviders, resolver);
                var placement = WorldgenConfig.current().biomeExclusions()
                    .apply(PlacementDefinitions.compile(result.definitions()), biomes);
                var resolved = authoring.resolve(result.definitions());
                var tuning = resolved.tuning();
                for (String warning : tuning.decorations().orphanedVariants(tuning.regions())) {
                    Rtg.LOGGER.warn("RTG definitions: {}. Ignoring its brushes.", warning);
                }

                if (resolved.compilation() != null) {
                    var settings = generator.generatorSettings().value();
                    var compiled = resolved.compilation();
                    var accessor = (SurfaceRuleSettingsAccessor) (Object) settings;
                    accessor.rtg$noiseRouter(compiled.settings().noiseRouter());
                    accessor.rtg$surfaceRule(compiled.settings().surfaceRule());
                    ((ResolvedNoiseSettings) (Object) settings)
                        .rtg$resolvedNoises(compiled.noises());
                    TerraBlenderSurfaces.apply(settings, biomes);
                }

                for (String warning : resolved.surfaces().warnings()) {
                    Rtg.LOGGER.warn("RTG definitions: {}. Ignoring its surface overrides.", warning);
                }

                source.bindAuthoring(resolved.tuning(), resolved.surfaces());
                source.bindMarkers(MarkerDefinitions.resolve(result.definitions()));
                WorldSettingsSnapshot.cache(server, resolved.tuning());
                var attachments = nativeFeatures.resolve(result.definitions());
                source.bindPlacement(placement, biomes, worldseed);
                ((NativeFeatureAccess) (Object) generator).rtg$attachFeatures(attachments);
                for (String warning : result.warnings()) {
                    Rtg.LOGGER.warn("RTG definitions: {}", warning);
                }

                Rtg.LOGGER.info("RTG definitions bound: {} accepted transactions, placement fingerprint {}",
                    result.accepted().size(), placement.fingerprint());
            }
            catch (IOException exception) {
                throw new IllegalStateException("Cannot load RTG authoring baseline", exception);
            }
        }
    }

    private record WorldContribution(WorldDefinitionContributor contributor, JsonObject settings,
                                     DefinitionView baseline) implements DefinitionContributor {

        @Override
        public void contribute(DefinitionSink sink) {

            contributor.contribute(settings.deepCopy(), baseline, sink);
        }
    }

    private static Map<String, DefinitionContributor> contributors() {

        var result = new TreeMap<String, DefinitionContributor>();
        for (var entry : RtgContributors.discover("rtg-definitions",
            DefinitionContributor.class)) {
            String id = entry.providerId() + ":definitions";
            if (result.putIfAbsent(id, entry.getEntrypoint()) != null) {
                throw new IllegalArgumentException("Multiple rtg-definitions entrypoints for " + id);
            }
        }

        return result;
    }

    public static DefinitionResolver.Result resolve(ResourceManager resources, HolderGetter<Biome> biomes,
                                                    Map<String, DefinitionContributor> contributors) {

        var resolver = new DefinitionResolver(PlacementDefinitions.baseline().documents(),
            List.of(new PlacementValidator(biomes, false)));
        return resolve(resources, contributors, resolver);
    }

    private static DefinitionResolver.Result resolve(ResourceManager resources,
                                                     Map<String, DefinitionContributor> contributors,
                                                     DefinitionResolver resolver) {

        resolver.contributors(contributors);
        var warnings = new ArrayList<String>();

        // Minecraft supplies packs from lowest to highest priority. Retain every visible layer in a stack.
        var priorities = new IdentityHashMap<PackResources, Integer>();
        try (var packs = resources.listPacks()) {
            var ordered = packs.toList();
            for (int index = 0; index < ordered.size(); index++) {
                priorities.put(ordered.get(index), index);
            }
        }

        var layers = new ArrayList<Layer>();
        for (var entry : resources.listResourceStacks("rtg/definitions", WorldDefinitions::json).entrySet()) {
            for (var resource : entry.getValue()) {
                Integer priority = priorities.get(resource.source());
                if (priority == null) {
                    throw new IllegalStateException("Definition resource has no pack priority: " + entry.getKey());
                }

                layers.add(new Layer(priority, entry.getKey(), resource));
            }
        }

        layers.sort(Comparator.comparingInt(Layer::priority).thenComparing(Layer::source));
        for (var layer : layers) {
            try (var reader = layer.resource().openAsReader()) {
                var json = JsonParser.parseReader(reader);
                if (!json.isJsonObject()) {
                    throw new IllegalArgumentException("Expected a definition layer object");
                }

                var document = DefinitionLayer.decode(json.getAsJsonObject(), layer.source());
                warnings.addAll(document.warnings());
                var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, layer.priority(),
                    layer.source());
                for (var transaction : document.transactions()) {
                    resolver.apply(origin, transaction.id(), transaction.edits());
                }
            }
            catch (IOException | IllegalArgumentException | JsonParseException exception) {
                warnings.add(layer.source() + ": " + exception.getMessage());
            }
        }

        var result = resolver.freeze();
        warnings.addAll(result.warnings());
        return new DefinitionResolver.Result(result.definitions(), result.accepted(), warnings);
    }

    private static boolean json(Identifier id) {

        return id.getPath().endsWith(".json");
    }

    private WorldDefinitions() {

    }
}

