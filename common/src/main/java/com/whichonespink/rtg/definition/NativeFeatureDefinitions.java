package com.whichonespink.rtg.definition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionValidator;
import com.whichonespink.rtg.api.definition.DefinitionView;

/**
 * Validates references that attach native placed features to biome decoration steps.
 *
 * <p>Construction captures the generator's existing biome feature settings and feature stages. Resolution
 * checks biome and feature references, rejects overlapping configured content, and preserves the step of
 * features already used elsewhere. Configured-feature references supply their own placement modifiers and
 * must include exactly one biome filter.
 *
 * <p>The result describes attachments for the generator's native pipeline. This class doesn't place blocks
 * or run a separate decoration pass.
 */
public final class NativeFeatureDefinitions implements DefinitionValidator {

    public static final DefinitionKey KEY = new DefinitionKey("rtg:native_features", "rtg:settings");
    private final RegistryAccess registries;
    private final Map<Biome, BiomeGenerationSettings> nativeSettings = new IdentityHashMap<>();
    private final Map<PlacedFeature, Set<Integer>> nativeSteps = new IdentityHashMap<>();

    public record Attachment(String id, Holder<Biome> biome, int step, Holder<PlacedFeature> feature,
                             String policyId) {

    }

    public NativeFeatureDefinitions(RegistryAccess registries,
                                    Function<Holder<Biome>, BiomeGenerationSettings> settings) {

        this.registries = registries;
        for (var biome : registries.lookupOrThrow(Registries.BIOME).listElements().toList()) {
            var value = settings.apply(biome);
            nativeSettings.put(biome.value(), value);
            for (int step = 0; step < value.features().size(); step++) {
                for (var feature : value.features().get(step)) {
                    var stages = nativeSteps.get(feature.value());
                    if (stages == null) {
                        stages = new HashSet<>();
                        nativeSteps.put(feature.value(), stages);
                    }

                    stages.add(step);
                }
            }
        }
    }

    public static Map<DefinitionKey, JsonObject> documents() {

        var document = new JsonObject();
        document.add("attachments", new JsonArray());
        return Map.of(KEY, document);
    }

    public List<Attachment> resolve(DefinitionView view) {

        try {
            return decode(view);
        }
        catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid native feature attachments: " + exception.getMessage(),
                exception);
        }
    }

    private List<Attachment> decode(DefinitionView view) {

        var document = view.document(KEY);
        if (document == null || !document.keySet().equals(Set.of("attachments"))
            || !document.get("attachments").isJsonArray()) {
            throw new IllegalArgumentException("Native features require an attachments list");
        }

        var entries = document.getAsJsonArray("attachments");
        if (entries.size() > 1024) {
            throw new IllegalArgumentException("Maximum 1024 native feature attachments");
        }

        var result = new ArrayList<Attachment>();
        var ids = new HashSet<String>();
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        for (var element : entries) {
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException("Native feature attachment must be an object");
            }

            var entry = element.getAsJsonObject();
            boolean placed = entry.has("placedFeature");
            var fields = placed ? Set.of("id", "biome", "step", "placedFeature")
                : Set.of("id", "biome", "step", "configuredFeature", "placement");
            if (!entry.keySet().equals(fields)) {
                throw new IllegalArgumentException("Unknown or missing native feature attachment field");
            }

            String id = Identifier.parse(string(entry, "id")).toString();
            if (!ids.add(id)) {
                throw new IllegalArgumentException("Duplicate native attachment ID " + id);
            }

            var biomeId = Identifier.parse(string(entry, "biome"));
            var foundBiome = registries.lookupOrThrow(Registries.BIOME).get(biomeId);
            if (foundBiome.isEmpty()) {
                throw new IllegalArgumentException("Unknown biome " + biomeId);
            }

            var biome = foundBiome.get();
            int step = GenerationStep.Decoration.valueOf(string(entry, "step").toUpperCase(Locale.ROOT)).ordinal();
            Holder<PlacedFeature> feature;
            String policyId;
            if (placed) {
                var featureId = Identifier.parse(string(entry, "placedFeature"));
                var foundFeature = registries.lookupOrThrow(Registries.PLACED_FEATURE).get(featureId);
                if (foundFeature.isEmpty()) {
                    throw new IllegalArgumentException("Unknown placed feature " + featureId);
                }

                feature = foundFeature.get();
                policyId = featureId.toString();
            }
            else {
                Identifier.parse(string(entry, "configuredFeature"));
                if (!entry.get("placement").isJsonArray() || entry.getAsJsonArray("placement").size() > 32) {
                    throw new IllegalArgumentException("Configured references need at most 32 placement modifiers");
                }

                var wrapper = new JsonObject();
                wrapper.add("feature", entry.get("configuredFeature"));
                wrapper.add("placement", entry.get("placement"));
                var decoded = PlacedFeature.DIRECT_CODEC.parse(ops, wrapper).getOrThrow();
                int filters = 0;
                for (var modifier : decoded.placement()) {
                    if (modifier instanceof BiomeFilter) {
                        filters++;
                    }
                }

                if (filters != 1) {
                    throw new IllegalArgumentException("Configured references require exactly one biome modifier");
                }

                feature = Holder.direct(decoded);
                var key = Identifier.parse(id);
                policyId = "rtg:attached/" + key.getNamespace() + "/" + key.getPath();
            }

            var attachment = new Attachment(id, biome, step, feature, policyId);
            validateExisting(attachment, result);
            result.add(attachment);
        }

        return List.copyOf(result);
    }

    private void validateExisting(Attachment attachment, List<Attachment> accepted) {

        var target = nativeSettings.get(attachment.biome().value()).features();
        boolean alreadyPresent = false;
        for (int step = 0; step < target.size(); step++) {
            for (var feature : target.get(step)) {
                if (feature.value() == attachment.feature().value()) {
                    if (step != attachment.step()) {
                        throw new IllegalArgumentException("An attached feature cannot change its native step");
                    }

                    alreadyPresent = true;
                }
            }
        }

        if (!alreadyPresent) {
            for (var step : target) {
                for (var feature : step) {
                    if (overlaps(feature.value(), attachment.feature().value())) {
                        throw new IllegalArgumentException("Attachment duplicates configured content already in biome: "
                            + attachment.id());
                    }
                }
            }
        }

        int count = 0;
        for (var other : accepted) {
            if (other.biome().value() == attachment.biome().value()) {
                count++;
                if (overlaps(other.feature().value(), attachment.feature().value())) {
                    throw new IllegalArgumentException(
                        "Duplicate configured content in attachments: " + attachment.id());
                }
            }

            if (other.feature().value() == attachment.feature().value() && other.step() != attachment.step()) {
                throw new IllegalArgumentException("A shared placed feature must use one generation step");
            }
        }

        if (count >= 64) {
            throw new IllegalArgumentException("Maximum 64 native attachments per biome");
        }

        // A registered feature retains its existing stage wherever it is already used.
        var stages = nativeSteps.get(attachment.feature().value());
        if (stages != null && (stages.size() != 1 || !stages.contains(attachment.step()))) {
            throw new IllegalArgumentException("Placed feature is already registered at another step");
        }
    }

    private static boolean overlaps(PlacedFeature first, PlacedFeature second) {

        try (var firstFeatures = first.getFeatures(); var secondFeatures = second.getFeatures()) {
            var firstValues = firstFeatures.toList();
            for (var candidate : secondFeatures.toList()) {
                for (var existing : firstValues) {
                    if (candidate.value() == existing.value()) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private static String string(JsonObject value, String name) {

        var field = value.get(name);
        if (field == null || !field.isJsonPrimitive() || !field.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Native attachment " + name + " must be a string");
        }

        return field.getAsString();
    }

    @Override
    public void validate(DefinitionView view) {

        resolve(view);
    }
}
