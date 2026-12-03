package com.whichonespink.rtg.biome.placement.enclave;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.placement.definition.PlacementCandidate;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

import static com.whichonespink.rtg.biome.placement.definition.PlacementCandidate.of;
import static com.whichonespink.rtg.biome.placement.definition.PlacementCandidate.runtimeId;
import static com.whichonespink.rtg.biome.placement.definition.PlacementConditions.Condition;
import static com.whichonespink.rtg.biome.placement.definition.PlacementConditions.conditions;
import static com.whichonespink.rtg.biome.placement.definition.PlacementConditions.signal;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.fields;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.finite;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.id;

/**
 * Compiled rules for placing a small biome pocket inside a host biome. The definition specifies the host,
 * replacement candidate, eligible initial biomes, site conditions, jitter, surrounding support and radius.
 * EnclavePlacement evaluates these rules without hardcoding the participating biome names.
 *
 * <p>Parsing validates the document structure and numeric bounds, rejects a replacement identical to its host,
 * and converts biome IDs to the names used by placement comparisons. Surrounding support uses a fixed
 * three-by-three grid. The radius formula must stay positive and no greater than half the site spacing
 * throughout its configured signal clamp.
 *
 * <p>This class doesn't sample terrain or verify registry membership. It supplies the compiled policy used by
 * an evaluator whose caller provides the geography and initial biome choices.
 */
public final class EnclaveDefinition {

    public enum Noise {TEMPERATURE, HUMIDITY}

    record Jitter(Noise noise, double amplitude, int offsetX, int offsetZ) {

    }

    final String id, host;
    final PlacementCandidate output;
    final Set<String> eligibleOriginalBiomes;
    final Condition[] conditions;
    final int spacing, offset, surroundSpacing, minHostSamples, minEligibleSamples;
    final Jitter jitterX, jitterZ;
    final double radiusBase, radiusVariation, radiusMin, radiusMax;
    final PlacementContext.Signal radiusSignal;

    private EnclaveDefinition(JsonObject root) {

        fields(root, "version", "id", "host", "biome", "family", "eligible_original_biomes", "when", "site", "surroundings", "radius");
        if (integer(root, "version", 1, 1) != 1) {
            throw new IllegalArgumentException("Unsupported enclave version");
        }

        id = id(root.get("id").getAsString());
        host = runtimeId(root.get("host").getAsString());
        output = of(root.get("biome").getAsString(), root.get("family").getAsString());
        if (host.equals(output.runtimeBiome())) {
            throw new IllegalArgumentException("Enclave must differ from host");
        }

        var allowed = new HashSet<String>();
        for (var entry : root.getAsJsonArray("eligible_original_biomes")) {
            if (!allowed.add(runtimeId(entry.getAsString()))) {
                throw new IllegalArgumentException("Duplicate eligible biome");
            }
        }

        if (allowed.isEmpty()) {
            throw new IllegalArgumentException("Enclave needs eligible original biomes");
        }

        eligibleOriginalBiomes = Set.copyOf(allowed);
        conditions = conditions(root);
        var site = root.getAsJsonObject("site");
        fields(site, "spacing", "offset", "jitter_x", "jitter_z");
        spacing = integer(site, "spacing", 1, 65536);
        offset = integer(site, "offset", 0, spacing - 1);
        jitterX = jitter(site.getAsJsonObject("jitter_x"));
        jitterZ = jitter(site.getAsJsonObject("jitter_z"));
        var surroundings = root.getAsJsonObject("surroundings");
        fields(surroundings, "spacing", "min_host_samples", "min_eligible_samples");
        surroundSpacing = integer(surroundings, "spacing", 1, 65536);

        // Fixed 3x3 stencil: authoring cannot accidentally request an unbounded neighbourhood.
        minHostSamples = integer(surroundings, "min_host_samples", 0, 9);
        minEligibleSamples = integer(surroundings, "min_eligible_samples", 0, 9);
        var radius = root.getAsJsonObject("radius");
        fields(radius, "base", "variation", "signal", "clamp_min", "clamp_max");
        radiusBase = finite(radius.get("base").getAsDouble());
        radiusVariation = finite(radius.get("variation").getAsDouble());
        radiusSignal = signal(radius.get("signal").getAsString());
        radiusMin = finite(radius.get("clamp_min").getAsDouble());
        radiusMax = finite(radius.get("clamp_max").getAsDouble());
        if (radiusMin > radiusMax) {
            throw new IllegalArgumentException("Inverted radius clamp");
        }

        double a = radiusBase + radiusVariation * radiusMin, b = radiusBase + radiusVariation * radiusMax;
        if (!Double.isFinite(a) || !Double.isFinite(b) || Math.min(a, b) <= 0 || Math.max(a, b) > spacing / 2.0) {
            throw new IllegalArgumentException("Radius must be positive and at most half the site spacing");
        }
    }

    private static Jitter jitter(JsonObject object) {

        fields(object, "noise", "amplitude", "offset_x", "offset_z");
        var noise = Noise.valueOf(object.get("noise").getAsString().toUpperCase(Locale.ROOT));
        double amplitude = finite(object.get("amplitude").getAsDouble());
        if (amplitude < 0 || amplitude > 4096) {
            throw new IllegalArgumentException("Invalid site jitter amplitude");
        }

        return new Jitter(noise, amplitude, integer(object, "offset_x", -1000000, 1000000), integer(object, "offset_z", -1000000, 1000000));
    }

    private static int integer(JsonObject object, String field, int min, int max) {

        double value = finite(object.get(field).getAsDouble());
        if (value != Math.rint(value) || value < min || value > max) {
            throw new IllegalArgumentException("Invalid enclave " + field);
        }

        return (int) value;
    }

    public static EnclaveDefinition parse(Reader reader) {

        return new EnclaveDefinition(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static EnclaveDefinition load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, EnclaveDefinition.class);
        }

        try (var stream = EnclaveDefinition.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing enclave resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid enclave definition " + resource, exception);
        }
    }
}
