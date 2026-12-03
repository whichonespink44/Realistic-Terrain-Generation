package com.whichonespink.rtg.biome.placement.definition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import static com.whichonespink.rtg.biome.placement.definition.PlacementCandidate.of;
import static com.whichonespink.rtg.biome.placement.definition.PlacementCandidate.runtimeId;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.fields;

/**
 * Defines which biomes participate in placement stages and which biomes fill named policy roles.
 * It also supplies replacement candidates and mild/frozen pairs for cold refinement. The placement stages
 * own the algorithms that use these relationships.
 *
 * <p>Loading validates memberships against this definition's catalogue and checks the freezing relationships
 * for ambiguity and missing participants. This isn't a lookup against Minecraft's biome registry.
 * Namespaced IDs are converted to runtime comparison names once, and the resulting maps and sets are immutable.
 *
 * <p>Missing groups, roles and replacements are errors. A missing freezing pair returns null, allowing the
 * cold stage to use its other refinement rules.
 */
public final class BiomeRelationships {

    private static final class Defaults {

        static final BiomeRelationships VALUE = load("/data/rtg/placement/biome_relationships.json");
    }

    public static BiomeRelationships defaults() {

        return Defaults.VALUE;
    }

    public record FreezePair(String mild, String frozen) {

    }

    private final Map<String, Set<String>> groups;
    private final Map<String, String> roles;
    private final Map<String, PlacementCandidate> outputs;
    private final Map<String, FreezePair> freezing;

    private BiomeRelationships(JsonObject root) {

        fields(root, "version", "groups", "roles", "outputs", "freezing");
        if (root.get("version").getAsDouble() != 1) {
            throw new IllegalArgumentException("Unsupported relationship version");
        }

        var groups = new HashMap<String, Set<String>>();
        for (var entry : root.getAsJsonObject("groups").entrySet()) {
            String name = key(entry.getKey());
            var entries = entry.getValue().getAsJsonArray();
            if (name.equals("underground_variants") && entries.isEmpty()) {
                groups.put(name, Set.of());
            }
            else {
                groups.put(name, biomes(entries));
            }
        }

        this.groups = Map.copyOf(groups);
        Set<String> catalogue = group("catalogue");
        for (var group : groups.values()) {
            if (!catalogue.containsAll(group)) {
                throw new IllegalArgumentException("Group references a biome outside the catalogue");
            }
        }

        var roles = new HashMap<String, String>();
        for (var entry : root.getAsJsonObject("roles").entrySet()) {
            roles.put(key(entry.getKey()), known(entry.getValue().getAsString(), catalogue));
        }

        this.roles = Map.copyOf(roles);
        var outputs = new HashMap<String, PlacementCandidate>();
        for (var entry : root.getAsJsonObject("outputs").entrySet()) {
            var json = entry.getValue().getAsJsonObject();
            fields(json, "biome", "family");
            known(json.get("biome").getAsString(), catalogue);
            outputs.put(key(entry.getKey()), of(json.get("biome").getAsString(), json.get("family").getAsString()));
        }

        this.outputs = Map.copyOf(outputs);
        var freezing = new HashMap<String, FreezePair>();
        for (var element : root.getAsJsonArray("freezing")) {
            var o = element.getAsJsonObject();
            fields(o, "sources", "mild", "frozen");
            var pair = new FreezePair(known(o.get("mild").getAsString(), catalogue),
                known(o.get("frozen").getAsString(), catalogue));
            if (pair.mild.equals(pair.frozen)) {
                throw new IllegalArgumentException("Freezing outputs must differ");
            }

            var sources = biomes(o.getAsJsonArray("sources"));
            if (!group("cold_sources").containsAll(sources)) {
                throw new IllegalArgumentException("Freezing sources must participate in cold refinement");
            }

            if (!sources.contains(pair.mild) || !sources.contains(pair.frozen)) {
                throw new IllegalArgumentException("Freezing pair must accept both outputs");
            }

            for (String source : sources) {
                if (freezing.putIfAbsent(source, pair) != null) {
                    throw new IllegalArgumentException("Ambiguous freezing source " + source);
                }
            }
        }

        this.freezing = Map.copyOf(freezing);
        if (!freezing.keySet().containsAll(group("cold_river_hosts"))) {
            throw new IllegalArgumentException("Cold river support needs freezing pairs");
        }
    }

    private static String key(String key) {

        if (!key.matches("[a-z][a-z0-9_]*")) {
            throw new IllegalArgumentException("Invalid relationship key " + key);
        }

        return key;
    }

    private static String known(String id, Set<String> catalogue) {

        String b = runtimeId(id);
        if (!catalogue.contains(b)) {
            throw new IllegalArgumentException("Unknown relationship biome " + id);
        }

        return b;
    }

    private static Set<String> biomes(JsonArray entries) {

        var result = new HashSet<String>();
        for (var entry : entries) {
            if (!result.add(runtimeId(entry.getAsString()))) {
                throw new IllegalArgumentException("Duplicate relationship biome");
            }
        }

        if (result.isEmpty()) {
            throw new IllegalArgumentException("Empty relationship group");
        }

        return Set.copyOf(result);
    }

    public Set<String> group(String key) {

        var value = groups.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing relationship group " + key);
        }

        return value;
    }

    public String role(String key) {

        var value = roles.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing relationship role " + key);
        }

        return value;
    }

    public PlacementCandidate replacement(String key) {

        var value = outputs.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing relationship output " + key);
        }

        return value;
    }

    /**
     * Null means this source uses other cold refinement rules.
     */
    public FreezePair freezing(String biome) {

        return freezing.get(biome);
    }

    public static BiomeRelationships parse(Reader reader) {

        return new BiomeRelationships(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static BiomeRelationships load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, BiomeRelationships.class);
        }

        try (var stream = BiomeRelationships.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing relationship resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid biome relationships " + resource, exception);
        }
    }
}
