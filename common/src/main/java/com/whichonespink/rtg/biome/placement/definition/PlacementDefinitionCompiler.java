package com.whichonespink.rtg.biome.placement.definition;

import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.enclave.EnclaveDefinition;
import com.whichonespink.rtg.biome.placement.maritime.CoastalDefinition;
import com.whichonespink.rtg.biome.placement.upland.MountainOwnershipDefinition;
import com.whichonespink.rtg.biome.placement.upland.UplandContinuityDefinition;

/**
 * Compiles the complete set of placement documents into a PlacementDefinitions snapshot. Its specification
 * list identifies each required document, its parser and the signals that document is allowed to request.
 *
 * <p>It validates signal availability, delegates format checks to the individual parsers, then checks biome
 * references against the relationship catalogue. This establishes consistency between definitions, not the
 * existence of those biomes in a world's registry. Registry binding is a separate step.
 *
 * <p>The snapshot retains detached source documents and origin descriptions for diagnostics. Its fingerprint
 * hashes document names and JSON in iteration order, so equivalent rules with different document ordering
 * or JSON representation aren't guaranteed to have the same fingerprint.
 */
final class PlacementDefinitionCompiler {

    private enum Kind {CATALOGUE, GATE, TREE, ENCLAVE, RELATIONSHIPS, COAST, OWNERSHIP, CONTINUITY}

    private record Spec(String name, Kind kind, Set<String> signals) {

    }

    private static Spec spec(String name, Kind kind, String signals) {

        return new Spec(name, kind, signals.isBlank() ? Set.of() : Set.of(signals.split(" ")));
    }

    private static final List<Spec> SPECS = List.of(
        spec("biome_relationships", Kind.RELATIONSHIPS, ""),
        spec("coastal_policy", Kind.COAST, ""),
        spec("cold_freezing", Kind.GATE, "temperature cold_support slope regional_height local_temperature"),
        spec("cold_ice_rejection", Kind.GATE,
            "temperature cold_support slope regional_height ice_support snowy_support"),
        spec("cold_ice_site", Kind.GATE, "slope local_height cold_region_membership openness maturity"),
        spec("cold_steep_lowland", Kind.GATE, "temperature cold_support slope regional_height"),
        spec("freshwater_variants", Kind.CATALOGUE,
            "temperature continentalness local_height river_influence lake_influence"),
        spec("hot_dry_hosts", Kind.CATALOGUE,
            "temperature humidity regional_height slope mesa_influence plateau_influence erosion"),
        spec("hot_dry_steep_fallback", Kind.CATALOGUE,
            "temperature humidity regional_height slope mesa_influence plateau_influence erosion"),
        spec("initial_land_routing", Kind.TREE,
            "temperature humidity weirdness erosion local_height mountain_influence cold_region_membership arid_regions_enabled arid_province mesa_influence plateau_influence rugged_influence lowland_influence"),
        spec("initial_wetland_site", Kind.GATE, "wetland_influence local_height temperature"),
        spec("initial_wetland_variants", Kind.CATALOGUE, "wetland_influence local_height temperature"),
        spec("island_hosts", Kind.CATALOGUE, "temperature"),
        spec("volcanic_provinces", Kind.CATALOGUE, ""),
        spec("beach_hosts", Kind.CATALOGUE, "temperature humidity"),
        spec("cave_lush_hosts", Kind.CATALOGUE, "humidity continentalness"),
        spec("cave_dripstone_hosts", Kind.CATALOGUE, "humidity continentalness"),
        spec("island_biomes", Kind.CATALOGUE, "island_influence local_height"),
        spec("island_site", Kind.GATE, "island_influence local_height"),
        spec("lake_site", Kind.GATE,
            "temperature continentalness local_height river_influence lake_influence wetland_influence"),
        spec("mountain_ownership", Kind.OWNERSHIP, ""),
        spec("ocean_basins", Kind.CATALOGUE, "temperature erosion mountain_influence steep_coast"),
        spec("ocean_shelves", Kind.CATALOGUE, "temperature erosion mountain_influence steep_coast"),
        spec("river_site", Kind.GATE, "temperature continentalness local_height river_influence lake_influence"),
        spec("shore_variants", Kind.CATALOGUE, "temperature erosion mountain_influence steep_coast"),
        spec("tropical_expansion", Kind.GATE, "temperature humidity slope species local_temperature local_humidity"),
        spec("tropical_hosts", Kind.CATALOGUE, "temperature humidity slope species"),
        spec("upland_cold", Kind.CATALOGUE,
            "temperature humidity slope regional_height exposure species mountain_core mountain_footprint regional_relief prominence local_height local_slope cold_region_membership"),
        spec("upland_continuity", Kind.CONTINUITY, ""),
        spec("upland_mountain_suitability", Kind.GATE,
            "temperature humidity slope regional_height exposure species mountain_core mountain_footprint regional_relief prominence local_height local_slope cold_region_membership"),
        spec("upland_peaks", Kind.CATALOGUE,
            "temperature humidity slope regional_height exposure species mountain_core mountain_footprint regional_relief prominence local_height local_slope cold_region_membership"),
        spec("upland_temperate", Kind.CATALOGUE,
            "temperature humidity slope regional_height exposure species mountain_core mountain_footprint regional_relief prominence local_height local_slope cold_region_membership"),
        spec("upland_warm_eligibility", Kind.GATE,
            "temperature humidity slope regional_height exposure species mountain_core mountain_footprint regional_relief prominence local_height local_slope cold_region_membership"),
        spec("wetland_hosts", Kind.CATALOGUE,
            "temperature humidity regional_height slope wetland_influence water_fraction variant_support"),
        spec("wetland_suitability", Kind.GATE,
            "temperature humidity regional_height slope wetland_influence water_fraction local_height local_temperature local_humidity"),
        spec("wetland_support", Kind.GATE,
            "support_count participant_count tropical_support wetland_support wetland_core_span"),
        spec("wetland_variant_support", Kind.GATE,
            "temperature humidity regional_height slope wetland_influence water_fraction"),
        spec("woodland_enclave", Kind.ENCLAVE,
            "temperature humidity openness species maturity slope regional_height water_fraction"),
        spec("woodland_hosts", Kind.CATALOGUE,
            "temperature humidity openness species maturity slope regional_height water_fraction")
    );

    static List<String> names() {

        var names = new ArrayList<String>();
        for (var spec : SPECS) {
            names.add(spec.name);
        }

        return List.copyOf(names);
    }

    static PlacementDefinitions compile(DefinitionView definitions) {

        var documents = new LinkedHashMap<String, JsonObject>();
        var origins = new LinkedHashMap<String, String>();
        for (var spec : SPECS) {
            var key = new DefinitionKey("rtg:placement", "rtg:" + spec.name);
            var document = definitions.document(key);
            if (document == null) {
                throw new IllegalArgumentException("Missing required placement definition " + key.id());
            }

            documents.put(spec.name, document);
            origins.put(spec.name, "resolved " + key.id());
        }

        for (var key : definitions.keys()) {
            if (key.type().equals("rtg:placement") && !documents.containsKey(key.id().replaceFirst("^rtg:", ""))) {
                throw new IllegalArgumentException("Unknown placement definition " + key.id());
            }
        }

        return compile(documents, origins);
    }

    static PlacementDefinitions compile(Map<String, JsonObject> documents, Map<String, String> origins) {

        var source = new LinkedHashMap<DefinitionKey, JsonObject>();
        for (var entry : documents.entrySet()) {
            source.put(new DefinitionKey("rtg:placement", "rtg:" + entry.getKey()), entry.getValue().deepCopy());
        }

        var sourceDocuments = Collections.unmodifiableMap(source);

        var compiled = new LinkedHashMap<String, Object>();
        for (var spec : SPECS) {
            var doc = documents.get(spec.name);
            try {
                validateSignals(doc, spec.signals, "$", 0);
                Reader reader = new StringReader(doc.toString());
                Object value = switch (spec.kind) {
                    case CATALOGUE -> PlacementCatalogue.parse(reader);
                    case GATE -> PlacementEligibility.parse(reader);
                    case TREE -> PlacementDecisionTree.parse(reader);
                    case ENCLAVE -> EnclaveDefinition.parse(reader);
                    case RELATIONSHIPS -> BiomeRelationships.parse(reader);
                    case COAST -> CoastalDefinition.parse(reader);
                    case OWNERSHIP -> MountainOwnershipDefinition.parse(reader);
                    case CONTINUITY -> UplandContinuityDefinition.parse(reader);
                };
                compiled.put(spec.name, value);
            }
            catch (RuntimeException exception) {
                throw new IllegalArgumentException("Invalid placement definition " + spec.name + " [" + origins.get(
                    spec.name) + "]: " + exception.getMessage(), exception);
            }
        }

        var relationships = (BiomeRelationships) compiled.get("biome_relationships");
        var ids = new TreeSet<String>();
        for (String id : relationships.group("catalogue")) {
            ids.add(BiomeIds.canonical(id));
        }

        for (var spec : SPECS) {
            validateReferences(documents.get(spec.name), ids, spec.name + " [" + origins.get(spec.name) + "]", "$", "");
        }

        var compiledValues = Map.copyOf(compiled);
        var biomeIds = Collections.unmodifiableSet(ids);
        var sourceOrigins = Map.copyOf(origins);
        String fingerprint;
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var entry : documents.entrySet()) {
                digest.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update(entry.getValue().toString().getBytes(StandardCharsets.UTF_8));
            }

            fingerprint = HexFormat.of().formatHex(digest.digest());
        }
        catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }

        return new PlacementDefinitions(sourceDocuments, compiledValues, biomeIds, sourceOrigins, fingerprint);
    }

    private static void validateSignals(JsonElement value, Set<String> allowed, String path, int depth) {

        if (depth > 128) {
            throw new IllegalArgumentException("Definition nested too deeply at " + path);
        }

        if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) {
                String key = entry.getKey();
                if (key.equals("signal") || key.equals("relative_to")) {
                    String signal = entry.getValue().getAsString().toLowerCase(Locale.ROOT);
                    if (!allowed.contains(signal)) {
                        throw new IllegalArgumentException("Signal " + signal + " unavailable at " + path + "." + key);
                    }
                }

                validateSignals(entry.getValue(), allowed, path + "." + key, depth + 1);
            }
        }
        else if (value.isJsonArray()) {
            int i = 0;
            for (var child : value.getAsJsonArray()) {
                validateSignals(child, allowed, path + "[" + i++ + "]", depth + 1);
            }
        }
    }

    private static void validateReferences(JsonElement value, Set<String> ids, String definition, String path,
                                           String key) {

        if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) {
                validateReferences(entry.getValue(), ids, definition, path + "." + entry.getKey(), entry.getKey());
            }
        }
        else if (value.isJsonArray()) {
            int i = 0;
            for (var child : value.getAsJsonArray()) {
                validateReferences(child, ids, definition, path + "[" + i++ + "]", key);
            }
        }
        else if (value.isJsonPrimitive() && Set.of("biome", "host", "eligible_original_biomes").contains(key)) {
            String id = value.getAsString();
            if (!ids.contains(id)) {
                throw new IllegalArgumentException("Unknown biome " + id + " in " + definition + " at " + path);
            }
        }
    }

    private PlacementDefinitionCompiler() {

    }
}
