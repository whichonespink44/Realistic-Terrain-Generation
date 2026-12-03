package com.whichonespink.rtg.biome.placement.definition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.RtgContributors;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Collects bundled placement documents and additive integration contributions before compilation.
 * It owns mutable JSON while definitions are being assembled. PlacementDefinitionCompiler validates the
 * completed documents and turns them into the rules used by placement stages.
 *
 * <p>Each contribution handle is valid only during its callback. A failed contribution freezes the builder,
 * because earlier edits in that callback may already have changed its documents. Building also freezes it,
 * even if compilation fails. Start a new builder rather than retrying either operation on a frozen one.
 *
 * <p>Automatic assembly calls Fabric integrations in provider ID order and rejects duplicate providers.
 * Explicit contributions run in the order they're supplied.
 */
public final class PlacementDefinitionBuilder {

    private final Map<String, JsonObject> documents = new LinkedHashMap<>();
    private final Map<String, String> origins = new LinkedHashMap<>();
    private final Predicate<String> mods;
    private boolean frozen;

    public PlacementDefinitionBuilder() {

        this(PlacementDefinitionBuilder::modLoaded);
    }

    public PlacementDefinitionBuilder(Predicate<String> mods) {

        this.mods = Objects.requireNonNull(mods);
        for (String name : PlacementDefinitionCompiler.names()) {
            String path = PlacementDefinitions.ROOT + name + ".json";
            try (var stream = PlacementDefinitionBuilder.class.getResourceAsStream(path)) {
                if (stream == null) {
                    throw new IllegalArgumentException("Missing placement definition " + path);
                }

                documents.put(name, JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
                origins.put(name, "rtg:" + path);
            }
            catch (IOException exception) {
                throw new IllegalStateException(path, exception);
            }
        }
    }

    public PlacementDefinitionBuilder contribute(String provider, PlacementIntegration integration) {

        if (frozen) {
            throw new IllegalStateException("Placement configuration already frozen");
        }

        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("Integration needs a provider ID");
        }

        final boolean[] active = {true};
        try {
            integration.contribute(new PlacementIntegration.Contributions() {
                private void check() {

                    if (!active[0] || frozen) {
                        throw new IllegalStateException("Contribution scope has ended: " + provider);
                    }
                }

                private JsonObject edit(String name) {

                    check();
                    var doc = documents.get(name);
                    if (doc == null) {
                        throw new IllegalArgumentException(provider + ": unknown definition " + name);
                    }

                    origins.put(name, origins.get(name) + "; " + provider);
                    return doc;
                }

                public boolean modLoaded(String id) {

                    check();
                    return mods.test(id);
                }

                public void addBiome(String biome, String... memberships) {

                    PlacementJson.id(biome);
                    var groups = edit("biome_relationships").getAsJsonObject("groups");
                    var all = new LinkedHashSet<String>(Arrays.asList(memberships));
                    all.add("catalogue");
                    for (String membership : all) {
                        var values = groups.getAsJsonArray(membership);
                        if (values == null) {
                            throw new IllegalArgumentException(provider + ": unknown membership " + membership);
                        }

                        if (!values.contains(new JsonPrimitive(biome))) {
                            values.add(biome);
                        }
                    }
                }

                public void addGroup(String catalogue, JsonObject group) {

                    var groups = edit(catalogue).getAsJsonArray("groups");
                    if (groups == null) {
                        throw new IllegalArgumentException(provider + ": not a catalogue: " + catalogue);
                    }

                    groups.add(group.deepCopy());
                }

                public void addAlternative(String catalogue, String group, JsonObject candidate) {

                    if (!catalogue.equals("woodland_hosts") && !catalogue.equals("wetland_hosts")
                        && !catalogue.equals("hot_dry_hosts") && !catalogue.equals("tropical_hosts")
                        && !catalogue.equals("volcanic_provinces")
                        && !catalogue.equals("island_hosts") && !catalogue.equals("beach_hosts")
                        && !catalogue.equals("cave_lush_hosts") && !catalogue.equals("cave_dripstone_hosts")) {
                        throw new IllegalArgumentException("Regional competition unavailable in " + catalogue);
                    }

                    var groups = edit(catalogue).getAsJsonArray("groups");
                    for (var entry : groups) {
                        if (entry.getAsJsonObject().get("id").getAsString().equals(group)) {
                            var object = entry.getAsJsonObject();
                            if (!object.has("alternatives")) {
                                object.add("alternatives", new JsonArray());
                            }

                            object.getAsJsonArray("alternatives").add(candidate.deepCopy());
                            return;
                        }
                    }

                    throw new IllegalArgumentException("Unknown competition group " + group);
                }

                public void addCandidate(String catalogue, String group, JsonObject candidate) {

                    var groups = edit(catalogue).getAsJsonArray("groups");
                    if (groups == null) {
                        throw new IllegalArgumentException(provider + ": not a catalogue: " + catalogue);
                    }

                    for (var entry : groups) {
                        if (entry.getAsJsonObject().get("id").getAsString().equals(group)) {
                            entry.getAsJsonObject().getAsJsonArray("candidates").add(candidate.deepCopy());
                            return;
                        }
                    }

                    throw new IllegalArgumentException(provider + ": unknown group " + group + " in " + catalogue);
                }
            });
        }
        catch (RuntimeException exception) {
            frozen = true;
            throw new IllegalArgumentException("Placement integration " + provider + " failed", exception);
        }
        finally {
            active[0] = false;
        }

        return this;
    }

    /**
     * Returns detached copies of the current documents without compiling or freezing the builder.
     */
    public Map<DefinitionKey, JsonObject> documents() {

        var result = new LinkedHashMap<DefinitionKey, JsonObject>();
        for (var entry : documents.entrySet()) {
            result.put(new DefinitionKey("rtg:placement", "rtg:" + entry.getKey()), entry.getValue().deepCopy());
        }

        return Collections.unmodifiableMap(result);
    }

    public PlacementDefinitions build() {

        if (frozen) {
            throw new IllegalStateException("Placement configuration already frozen");
        }

        frozen = true;
        return PlacementDefinitionCompiler.compile(documents, origins);
    }

    static PlacementDefinitions assemble() {

        var builder = new PlacementDefinitionBuilder();
        var entries = new ArrayList<>(
            RtgContributors.discover("rtg-placement", PlacementIntegration.class));
        entries.sort(Comparator.comparing(PlacementDefinitionBuilder::providerId));
        var providers = new HashSet<String>();
        for (var entry : entries) {
            String provider = entry.providerId();
            if (!providers.add(provider)) {
                throw new IllegalArgumentException("Multiple rtg-placement entrypoints for " + provider);
            }

            builder.contribute(provider, entry.getEntrypoint());
        }

        return builder.build();
    }

    private static String providerId(
        Contributor<PlacementIntegration> entry) {

        return entry.providerId();
    }

    private static boolean modLoaded(String id) {

        return RtgPlatform.isModLoaded(id);
    }

}
