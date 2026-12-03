package com.whichonespink.rtg.biome.placement.definition;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;

/**
 * Holds compiled placement rules, their source documents and the biome IDs they refer to. The lazy baseline
 * combines bundled definitions with Fabric integration contributions. World-resolved documents can be compiled
 * into separate snapshots without changing that baseline.
 *
 * <p>Placement stages read typed rules from this snapshot. Binding resolves every declared biome through a
 * caller-supplied registry lookup and fails if one is missing. Registry entries aren't retained here.
 *
 * <p>Exclusion variants share the source documents and unchanged rules, but wrap catalogues with exclusion
 * handling and carry a fallback biome and a derived fingerprint. Source documents returned to callers are
 * deep copies, so authoring edits don't change the snapshot.
 */
public final class PlacementDefinitions {

    static final String ROOT = "/data/rtg/placement/";

    private static final class Baseline {

        static final PlacementDefinitions VALUE = PlacementDefinitionBuilder.assemble();
    }

    private final Map<DefinitionKey, JsonObject> documents;
    private final Map<String, Object> compiled;
    private final Set<String> biomeIds;
    private final Map<String, String> origins;
    private final String fingerprint;

    private final Set<String> excluded;
    private final String fallbackBiome;

    public boolean excluded(String id) {

        return excluded.contains(id);
    }

    public String fallbackBiome() {

        return fallbackBiome;
    }

    /**
     * Adds exclusion handling to this snapshot. An empty set returns this instance, leaving its fallback unchanged.
     */
    public PlacementDefinitions withExclusions(Set<String> excluded, String fallback) {

        if (excluded.isEmpty()) {
            return this;
        }

        return new PlacementDefinitions(this, excluded, fallback);
    }

    private PlacementDefinitions(PlacementDefinitions source, Set<String> excluded, String fallback) {

        this.documents = source.documents;
        this.origins = source.origins;
        this.biomeIds = source.biomeIds;
        var identities = new HashSet<>(excluded);
        for (String id : excluded) {
            if (id.startsWith("minecraft:")) {
                identities.add(id.substring("minecraft:".length()));
            }
        }

        // Keep short vanilla IDs alongside namespaced IDs to avoid canonicalising each sample.
        this.excluded = Set.copyOf(identities);
        this.fallbackBiome = fallback;
        var compiled = new LinkedHashMap<String, Object>();
        for (var entry : source.compiled.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof PlacementCatalogue catalogue) {
                value = catalogue.withExclusions(this.excluded);
            }

            compiled.put(entry.getKey(), value);
        }

        this.compiled = Map.copyOf(compiled);
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(source.fingerprint.getBytes(StandardCharsets.UTF_8));
            digest.update(new TreeSet<>(excluded).toString().getBytes(StandardCharsets.UTF_8));
            digest.update(fallback.getBytes(StandardCharsets.UTF_8));
            this.fingerprint = HexFormat.of().formatHex(digest.digest());
        }
        catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public static PlacementDefinitions baseline() {

        return Baseline.VALUE;
    }

    /**
     * Returns detached source documents. Editing their JSON does not change this snapshot.
     */
    public Map<DefinitionKey, JsonObject> documents() {

        var copy = new LinkedHashMap<DefinitionKey, JsonObject>();
        for (var entry : documents.entrySet()) {
            copy.put(entry.getKey(), entry.getValue().deepCopy());
        }

        return Collections.unmodifiableMap(copy);
    }

    public String fingerprint() {

        return fingerprint;
    }

    public Set<String> biomeIds() {

        return biomeIds;
    }

    public String origin(String definition) {

        return origins.get(definition);
    }

    public <T> T definition(String name, Class<T> type) {

        var value = compiled.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Unknown placement definition " + name);
        }

        return type.cast(value);
    }

    /**
     * Resolves every declared biome. Missing entries report the relationship definition origins.
     */
    public <T> Map<String, T> bind(java.util.function.Function<String, T> lookup) {

        var result = new LinkedHashMap<String, T>();
        for (String id : biomeIds) {
            T value = lookup.apply(id);
            if (value == null) {
                throw new IllegalArgumentException(
                    "RTG placement biome " + id + " is absent from this world's registry; declared by " + origins.get(
                        "biome_relationships"));
            }

            result.put(id, value);
        }

        return Collections.unmodifiableMap(result);
    }

    public static boolean bundled(String resource) {

        return resource.startsWith(ROOT);
    }

    public static <T> T get(String resource, Class<T> type) {

        String name = resource.substring(ROOT.length()).replaceFirst("\\.json$", "");
        Object value = baseline().compiled.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Unknown placement definition " + resource);
        }

        return type.cast(value);
    }

    /**
     * Compiles a separate snapshot from resolved documents without changing the baseline.
     */
    public static PlacementDefinitions compile(DefinitionView definitions) {

        return PlacementDefinitionCompiler.compile(definitions);
    }

    PlacementDefinitions(Map<DefinitionKey, JsonObject> documents, Map<String, Object> compiled,
                         Set<String> biomeIds, Map<String, String> origins, String fingerprint) {

        this.documents = documents;
        this.compiled = compiled;
        this.biomeIds = biomeIds;
        this.origins = origins;
        this.fingerprint = fingerprint;
        this.excluded = Set.of();
        this.fallbackBiome = "minecraft:plains";
    }
}
