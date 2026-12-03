package com.whichonespink.rtg.biome.placement.definition;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Checks catalogue priority, exclusions and deterministic weighted selection.
 *
 * <p>Instrumented contexts record signal and region reads, including short-circuit behaviour.
 * Fixed result digests protect weighted choices across fixture inputs, while validation checks
 * cover malformed catalogue definitions. No world or terrain sampler is needed.</p>
 */
public final class PlacementCatalogueTest {

    public static void run() {

        orderingAndExclusions();
        weightedSelection();
        validation();
    }

    private static void orderingAndExclusions() {

        var low = group("test:low", 0, false, rule("minecraft:plains", 0, false));
        var high = group("test:high", 10, true, rule("minecraft:forest", 0, false),
            rule("minecraft:birch_forest", 20, true));
        var catalogue = parse(document(low, high));
        var hot = new Context(1, 0, false);
        check(catalogue.select(hot).runtimeBiome().equals("birch_forest"), "Group and rule priorities descend");
        check(hot.reads.equals(List.of(PlacementContext.Signal.TEMPERATURE, PlacementContext.Signal.TEMPERATURE)),
            "Selected group and candidate conditions retain evaluation order");
        check(catalogue.explain(new Context(1, 0, false)).group().equals("test:high"), "Explanation selects same group");
        check(catalogue.select(new Context(0, 0, false)).runtimeBiome().equals("plains"), "Lower group fallback");
        check(!catalogue.hasCompetition(), "Ordinary rules do not need a region key");
        check(catalogue.family("birch_forest").equals("L"), "Family lookup uses runtime IDs");
        check(catalogue.family("minecraft:birch_forest") == null, "Family lookup does not canonicalise IDs");
        check(!catalogue.eligible("forest", new Context(1, 0, false)), "Only first matching ordinary rule is eligible");
        var filtered = catalogue.withExclusions(Set.of("minecraft:birch_forest"));
        check(filtered.select(new Context(1, 0, false)).runtimeBiome().equals("forest"), "Skip excluded rule");
        check(filtered.eligible("forest", new Context(1, 0, false)), "Eligibility skips excluded rule");
        check(!filtered.eligible("birch_forest", null), "Excluded eligibility returns before reading context");
        var exhausted = filtered.withExclusions(Set.of("minecraft:birch_forest", "minecraft:forest"));
        check(exhausted.select(new Context(1, 0, false)).runtimeBiome().equals("birch_forest"),
            "Exhausted group returns first rejected candidate for final routing");
        check(catalogue.select(new Context(1, 0, false)).runtimeBiome().equals("birch_forest"),
            "Exclusions leave original catalogue unchanged");
    }

    private static void weightedSelection() {

        var group = group("test:weighted", 0, false, rule("minecraft:plains", 0, false));
        var alternatives = new JsonArray();
        alternatives.add(alternative("test:z", 7, true));
        alternatives.add(alternative("test:a", .75, false));
        group.add("alternatives", alternatives);
        var root = document(group);
        var catalogue = parse(root);
        var reversed = root.deepCopy();
        var reverseAlternatives = new JsonArray();
        reverseAlternatives.add(alternatives.get(1).deepCopy());
        reverseAlternatives.add(alternatives.get(0).deepCopy());
        reversed.getAsJsonArray("groups").get(0).getAsJsonObject().add("alternatives", reverseAlternatives);
        var reordered = parse(reversed);
        check(catalogue.hasCompetition(), "Alternatives enable competition");
        check(catalogue.eligible("test:z", new Context(1, 0, false)), "Alternative eligibility needs no region key");
        check(!catalogue.eligible("test:z", new Context(0, 0, false)), "Alternative eligibility checks conditions");
        var allExcluded = catalogue.withExclusions(Set.of("minecraft:plains", "test:a", "test:z"));
        check(allExcluded.hasCompetition(), "Exclusions do not change competition flag");
        var exhaustedContext = new Context(1, 5, true);
        check(allExcluded.select(exhaustedContext).runtimeBiome().equals("plains"), "Exhausted weighted fallback");
        check(exhaustedContext.regionReads == 1, "Weighted catalogue still reads region when all options excluded");
        check(exhaustedContext.reads.isEmpty(), "Excluded alternatives do not evaluate conditions");
        var baseExcluded = catalogue.withExclusions(Set.of("minecraft:plains"));
        var variantExcluded = catalogue.withExclusions(Set.of("test:a"));
        var results = new StringBuilder();
        for (long region : new long[]{Long.MIN_VALUE, -1024, -1, 0, 1, 1024, Long.MAX_VALUE}) {
            appendResults(results, catalogue, reordered, baseExcluded, variantExcluded, region);
        }

        for (long region = 0; region < 1024; region++) {
            appendResults(results, catalogue, reordered, baseExcluded, variantExcluded, region);
        }

        check(digest(results.toString()).equals(
            "ab5432b6abcba272c58722cfca7038fcba0c2598bbb5d1326aecca96d1aadae6"), "Exact weighted selections and exclusions");

        // Matching group and alternative salts exercise the ordinary candidate's tie precedence.
        var tie = group("test:a", 0, false, rule("minecraft:plains", 0, false));
        var tiedAlternatives = new JsonArray();
        tiedAlternatives.add(alternative("test:a", 4, false));
        tie.add("alternatives", tiedAlternatives);
        var tiedCatalogue = parse(document(tie));
        for (long region = -16; region < 16; region++) {
            check(tiedCatalogue.select(new Context(0, region, true)).runtimeBiome().equals("plains"),
                "Equal scores retain ordinary candidate");
        }
    }

    private static void appendResults(StringBuilder results, PlacementCatalogue catalogue,
                                      PlacementCatalogue reordered, PlacementCatalogue baseExcluded,
                                      PlacementCatalogue variantExcluded, long region) {

        for (double temperature : new double[]{0, 1}) {
            var context = new Context(temperature, region, true);
            var selected = catalogue.select(context);
            check(selected.equals(reordered.select(new Context(temperature, region, true))),
                "Alternative document order does not change selection");
            check(context.regionReads == 1, "One region read per weighted selection");
            results.append(selected.biome()).append('\n');
            results.append(baseExcluded.select(new Context(temperature, region, true)).biome()).append('\n');
            results.append(variantExcluded.select(new Context(temperature, region, true)).biome()).append('\n');
        }
    }

    private static void validation() {

        invalid(document(), "Catalogue needs an unconditional lowest-priority group");
        invalid(document(group("test:g", 0, false)),
            "Group needs an unconditional lowest-priority candidate: test:g");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, true))),
            "Group needs an unconditional lowest-priority candidate: test:g");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false),
            rule("minecraft:forest", 1, false))), "Unreachable candidates after unconditional rule: test:g");
        invalid(document(group("test:g", 0, true, rule("minecraft:plains", 0, false))),
            "Catalogue needs an unconditional lowest-priority group");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false)),
                group("test:h", 1, false, rule("minecraft:forest", 0, false))),
            "Unreachable groups after unconditional group");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false)),
            group("test:g", 1, true, rule("minecraft:forest", 0, false))), "Duplicate group ID/priority: test:g");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false)),
            group("test:h", 0, true, rule("minecraft:forest", 0, false))), "Duplicate group ID/priority: test:h");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false),
            rule("minecraft:forest", 0, true))), "Duplicate candidate/priority in test:g");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false),
            rule("minecraft:plains", 1, true))), "Duplicate candidate/priority in test:g");
        var conflicting = rule("minecraft:plains", 0, false);
        conflicting.addProperty("family", "U");
        invalid(document(group("test:g", 0, false, rule("minecraft:plains", 0, false)),
            group("test:h", 1, true, conflicting)), "Conflicting terrain families for minecraft:plains");
        for (double weight : new double[]{0, -1, Math.nextUp(1000.0)}) {
            var group = group("test:g", 0, false, rule("minecraft:plains", 0, false));
            var alternatives = new JsonArray();
            alternatives.add(alternative("test:a", weight, false));
            group.add("alternatives", alternatives);
            invalid(document(group), "Alternative weight must be in (0,1000]");
        }

        var duplicate = group("test:g", 0, false, rule("minecraft:plains", 0, false));
        var alternatives = new JsonArray();
        alternatives.add(alternative("minecraft:plains", -1, false));
        duplicate.add("alternatives", alternatives);
        invalid(document(duplicate), "Duplicate alternative in test:g");
    }

    private static JsonObject document(JsonObject... groups) {

        var root = new JsonObject();
        root.addProperty("version", 1);
        var array = new JsonArray();
        for (var group : groups) {
            array.add(group);
        }

        root.add("groups", array);
        return root;
    }

    private static JsonObject group(String id, int priority, boolean conditional, JsonObject... rules) {

        var group = new JsonObject();
        group.addProperty("id", id);
        group.addProperty("priority", priority);
        group.add("when", conditions(conditional));
        var array = new JsonArray();
        for (var rule : rules) {
            array.add(rule);
        }

        group.add("candidates", array);
        return group;
    }

    private static JsonObject rule(String biome, int priority, boolean conditional) {

        var rule = new JsonObject();
        rule.addProperty("biome", biome);
        rule.addProperty("family", "L");
        rule.addProperty("priority", priority);
        rule.add("when", conditions(conditional));
        return rule;
    }

    private static JsonObject alternative(String biome, double weight, boolean conditional) {

        var alternative = rule(biome, 0, conditional);
        alternative.remove("priority");
        alternative.addProperty("weight", weight);
        return alternative;
    }

    private static JsonArray conditions(boolean conditional) {

        var result = new JsonArray();
        if (conditional) {
            var condition = new JsonObject();
            condition.addProperty("signal", "temperature");
            condition.addProperty("operator", "gt");
            condition.addProperty("value", .5);
            result.add(condition);
        }

        return result;
    }

    private static PlacementCatalogue parse(JsonObject root) {

        return PlacementCatalogue.parse(new StringReader(root.toString()));
    }

    private static void invalid(JsonObject root, String message) {

        try {
            parse(root);
            throw new AssertionError("Invalid catalogue accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals(message), "Catalogue validation: " + exception.getMessage());
        }
    }

    private static String digest(String value) {

        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    private static final class Context implements PlacementContext {

        private final double temperature;
        private final long region;
        private final boolean allowRegion;
        private final List<Signal> reads = new ArrayList<>();
        private int regionReads;

        private Context(double temperature, long region, boolean allowRegion) {

            this.temperature = temperature;
            this.region = region;
            this.allowRegion = allowRegion;
        }

        public double value(Signal signal) {

            check(signal == Signal.TEMPERATURE, "Unexpected signal read");
            reads.add(signal);
            return temperature;
        }

        public long regionKey() {

            check(allowRegion, "Unexpected regional sampling");
            regionReads++;
            return region;
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
