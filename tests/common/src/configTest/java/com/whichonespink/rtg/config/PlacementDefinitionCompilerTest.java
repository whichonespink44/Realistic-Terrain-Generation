package com.whichonespink.rtg.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitionBuilder;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Checks placement compilation against fixed baseline documents and fingerprints.
 *
 * <p>Assertions compare builder and resolved-definition output, deterministic ordering, detached
 * JSON snapshots and exclusion handling. Invalid documents check validation order and retained
 * causes. These checks protect compiled definitions rather than sampled world placement.</p>
 */
final class PlacementDefinitionCompilerTest {

    static void run() {

        var baseline = new PlacementDefinitionBuilder(PlacementDefinitionCompilerTest::absent).build();
        var documents = baseline.documents();
        check(baseline.fingerprint().equals(
            "dfb2aa2e49469acae3a4df2fdaab7d782c6fe0c50ceb3c66e55aac23aafea8fc"), "Exact baseline fingerprint");
        check(digest(documents.toString()).equals(
            "c11dc47bcd8096ae11d7460e36d1220ada6735250a4b6332ead9df523a2c5557"), "Exact documents baseline");
        check(digest(baseline.biomeIds().toString()).equals(
            "3f9416455e7f5bafdec4c55dd78cda7574c8e16c5c6db7cdd594548d10debeb0"), "Exact IDs baseline");
        var compiled = PlacementDefinitions.compile(new View(documents));
        check(compiled.fingerprint().equals(baseline.fingerprint()), "Builder and resolved fingerprints match");
        check(compiled.documents().equals(documents), "Builder and resolved documents match");
        check(compiled.biomeIds().equals(baseline.biomeIds()), "Builder and resolved biome IDs match");
        check(new ArrayList<>(compiled.documents().keySet()).equals(new ArrayList<>(documents.keySet())),
            "Document iteration order is retained");
        var reversed = new ArrayList<>(documents.keySet());
        Collections.reverse(reversed);
        var shuffled = new LinkedHashMap<DefinitionKey, JsonObject>();
        for (var key : reversed) {
            shuffled.put(key, documents.get(key));
        }

        check(PlacementDefinitions.compile(new View(shuffled)).fingerprint().equals(baseline.fingerprint()),
            "Resolved documents are compiled in specification order");
        var changed = new LinkedHashMap<>(baseline.documents());
        changed.get(key("woodland_hosts")).getAsJsonArray("groups").get(0).getAsJsonObject()
            .addProperty("priority", 101);
        check(baseline.documents().equals(documents), "Published JSON is detached");
        var candidate = PlacementDefinitions.compile(new View(changed));
        String candidateFingerprint = candidate.fingerprint();
        changed.get(key("woodland_hosts")).getAsJsonArray("groups").get(0).getAsJsonObject()
            .addProperty("priority", 102);
        check(candidate.documents().get(key("woodland_hosts")).getAsJsonArray("groups").get(0)
            .getAsJsonObject().get("priority").getAsInt() == 101, "Compilation snapshots input JSON");
        check(candidate.fingerprint().equals(candidateFingerprint), "Input mutation does not alter fingerprint");
        check(!candidateFingerprint.equals(baseline.fingerprint()), "Raw document changes affect fingerprint");

        var excluded = baseline.withExclusions(Set.of("minecraft:birch_forest"), "minecraft:plains");
        check(excluded.excluded("birch_forest") && excluded.excluded("minecraft:birch_forest"),
            "Exclusions retain vanilla aliases");
        check(!baseline.excluded("birch_forest"), "Exclusions do not alter baseline");
        check(excluded.biomeIds().equals(baseline.biomeIds()), "Exclusions retain required biome set");
        check(excluded.documents().equals(documents), "Exclusions retain source documents");
        check(excluded.fallbackBiome().equals("minecraft:plains"), "Fallback is retained");
        check(baseline.withExclusions(Set.of(), "minecraft:desert") == baseline,
            "Empty exclusions retain existing identity and fallback");
        check(excluded.fingerprint().equals(
            "dfb7f0338a3bb58601054249bfd48342a442bb114e7dccd151148af2fc0100d5"), "Exact exclusions baseline");

        var invalid = new LinkedHashMap<>(baseline.documents());
        invalid.remove(key("biome_relationships"));
        invalid.remove(key("coastal_policy"));
        invalid.put(key("unknown"), new JsonObject());
        fails(invalid, "Missing required placement definition rtg:biome_relationships", null);
        invalid = new LinkedHashMap<>(baseline.documents());
        invalid.put(key("unknown"), new JsonObject());
        fails(invalid, "Unknown placement definition rtg:unknown", null);
        invalid = new LinkedHashMap<>(baseline.documents());
        invalid.get(key("coastal_policy")).addProperty("signal", "not_a_signal");
        invalid.get(key("cold_freezing")).addProperty("signal", "also_invalid");
        fails(invalid, "Invalid placement definition coastal_policy [resolved rtg:coastal_policy]: "
            + "Signal not_a_signal unavailable at $.signal", "Signal not_a_signal unavailable at $.signal");
        invalid = new LinkedHashMap<>(baseline.documents());
        invalid.get(key("woodland_hosts")).getAsJsonArray("groups").get(0).getAsJsonObject()
            .getAsJsonArray("candidates").get(0).getAsJsonObject().addProperty("biome", "test:missing");
        fails(invalid, "Unknown biome test:missing in woodland_hosts [resolved rtg:woodland_hosts] "
            + "at $.groups[0].candidates[0].biome", null);
        invalid = new LinkedHashMap<>(baseline.documents());
        invalid.get(key("woodland_hosts")).getAsJsonArray("groups").get(0).getAsJsonObject()
            .getAsJsonArray("candidates").get(0).getAsJsonObject().addProperty("biome", "test:missing");
        invalid.get(key("cold_freezing")).addProperty("signal", "not_a_signal");
        fails(invalid, "Invalid placement definition cold_freezing [resolved rtg:cold_freezing]: "
            + "Signal not_a_signal unavailable at $.signal", "Signal not_a_signal unavailable at $.signal");
    }

    private static boolean absent(String id) {

        return false;
    }

    private static DefinitionKey key(String name) {

        return new DefinitionKey("rtg:placement", "rtg:" + name);
    }

    private static void fails(Map<DefinitionKey, JsonObject> documents, String message, String cause) {

        try {
            PlacementDefinitions.compile(new View(documents));
            throw new AssertionError("Invalid definitions accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals(message), "Error preserved: " + exception.getMessage());
            if (cause == null) {
                check(exception.getCause() == null, "No additional error wrapper");
            }
            else {
                check(exception.getCause() instanceof IllegalArgumentException
                    && exception.getCause().getMessage().equals(cause), "Validation cause preserved");
            }
        }
    }

    private record View(Map<DefinitionKey, JsonObject> documents) implements DefinitionView {

        @Override
        public Set<DefinitionKey> keys() {

            return documents.keySet();
        }

        @Override
        public JsonObject document(DefinitionKey key) {

            var document = documents.get(key);
            if (document == null) {
                return null;
            }

            return document.deepCopy();
        }
    }

    private static String digest(String text) {

        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
