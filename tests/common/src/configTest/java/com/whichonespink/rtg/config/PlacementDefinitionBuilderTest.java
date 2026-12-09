package com.whichonespink.rtg.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitionBuilder;
import com.whichonespink.rtg.biome.placement.definition.PlacementIntegration;
import com.whichonespink.rtg.compat.biomesoplenty.BopPlacementIntegration;

/**
 * Checks the placement builder's contribution lifecycle and integration output.
 *
 * <p>Fixtures verify contribution order, copied inputs, expired contribution access and frozen
 * builder behaviour after success or failure. Baseline and BOP fingerprints protect the compiled
 * definition output without requiring BOP to run in a world.</p>
 */
final class PlacementDefinitionBuilderTest {

    static void run() {

        var plain = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent).build();
        var inactive = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent)
            .contribute("rtg", new BopPlacementIntegration()).build();
        check(plain.fingerprint().equals(inactive.fingerprint()), "Absent BOP leaves baseline unchanged");
        var bop = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::bop)
            .contribute("rtg", new BopPlacementIntegration()).build();
        check(bop.fingerprint().equals(
            "374fb40bccee8cd2345d074628fedacb413c55d32c1a780632f95b2fe60c02e5"), "Exact BOP fingerprint");

        var builder = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent);
        var first = new Addition("test:first");
        var second = new Addition("test:second");
        builder.contribute("z", first).contribute("a", second).contribute("z", first);
        fails(first::lateEdit, "Contribution scope has ended: z");
        fails(first::lateQuery, "Contribution scope has ended: z");
        var result = builder.build();
        var members = result.documents().get(key("biome_relationships")).getAsJsonObject("groups")
            .getAsJsonArray("catalogue");
        check(members.get(members.size() - 2).getAsString().equals("test:first")
                && members.get(members.size() - 1).getAsString().equals("test:second"),
            "Direct contributions retain call order and duplicate memberships are suppressed");
        check(result.origin("biome_relationships").equals(
            "rtg:/data/rtg/placement/biome_relationships.json; z; a; z"), "Origin records every edit in order");
        fails(builder::build, "Placement configuration already frozen");
        fails(new More(builder)::run, "Placement configuration already frozen");
        var detached = builder.documents();
        detached.get(key("biome_relationships")).addProperty("version", 99);
        check(builder.documents().get(key("biome_relationships")).get("version").getAsInt() == 1,
            "Frozen builder snapshots remain detached and readable");

        var failed = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent);
        var broken = new Addition("test:partial");
        broken.failure = new IllegalStateException("broken integration");
        try {
            failed.contribute("broken", broken);
            throw new AssertionError("Contribution failure accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals("Placement integration broken failed")
                && exception.getCause() == broken.failure, "Provider wrapper and cause retained");
        }

        check(failed.documents().get(key("biome_relationships")).getAsJsonObject("groups")
                .getAsJsonArray("catalogue").contains(new JsonPrimitive("test:partial")),
            "Failed contributions retain partial edits for diagnostics");
        fails(broken::lateEdit, "Contribution scope has ended: broken");
        fails(failed::build, "Placement configuration already frozen");
        fails(new More(failed)::run, "Placement configuration already frozen");

        var invalid = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent);
        invalid.contribute("invalid", new InvalidGroup());
        try {
            invalid.build();
            throw new AssertionError("Invalid group compiled");
        }
        catch (IllegalArgumentException expected) {
            check(expected.getMessage().startsWith("Invalid placement definition woodland_hosts"),
                "Compilation retains definition context");
        }

        fails(invalid::build, "Placement configuration already frozen");
        fails(new More(invalid)::run, "Placement configuration already frozen");
        copiedInputs();
    }

    private static void copiedInputs() {

        var builder = new PlacementDefinitionBuilder(PlacementDefinitionBuilderTest::absent);
        var original = builder.documents().get(key("woodland_hosts")).getAsJsonArray("groups")
            .get(0).getAsJsonObject();
        var copies = new Copies(original);
        builder.contribute("copies", copies);
        var snapshot = builder.documents();
        copies.group.addProperty("id", "test:mutated");
        copies.candidate.addProperty("biome", "test:mutated");
        copies.alternative.addProperty("biome", "test:mutated");
        check(builder.documents().equals(snapshot), "Group, candidate and alternative inputs are copied");
    }

    private static final class Addition implements PlacementIntegration {

        private final String biome;
        private PlacementIntegration.Contributions retained;
        private RuntimeException failure;

        private Addition(String biome) {

            this.biome = biome;
        }

        @Override
        public void contribute(PlacementIntegration.Contributions definitions) {

            retained = definitions;
            check(!definitions.modLoaded("missing"), "Injected mod lookup is used");
            definitions.addBiome(biome, "woodland_sources");
            if (failure != null) {
                throw failure;
            }
        }

        private void lateEdit() {

            retained.addBiome("test:late");
        }

        private void lateQuery() {

            retained.modLoaded("missing");
        }
    }

    private record More(PlacementDefinitionBuilder builder) {

        void run() {

            builder.contribute("later", new Addition("test:later"));
        }
    }

    private static final class InvalidGroup implements PlacementIntegration {

        @Override
        public void contribute(PlacementIntegration.Contributions definitions) {

            definitions.addGroup("woodland_hosts", new JsonObject());
        }
    }

    private static final class Copies implements PlacementIntegration {

        private final JsonObject group;
        private final JsonObject candidate;
        private final JsonObject alternative;

        private Copies(JsonObject original) {

            group = original.deepCopy();
            group.addProperty("id", "test:group");
            candidate = original.getAsJsonArray("candidates").get(0).getAsJsonObject().deepCopy();
            alternative = candidate.deepCopy();
        }

        @Override
        public void contribute(PlacementIntegration.Contributions definitions) {

            definitions.addGroup("woodland_hosts", group);
            definitions.addCandidate("woodland_hosts", "test:group", candidate);
            definitions.addAlternative("woodland_hosts", "test:group", alternative);
        }
    }

    private static boolean absent(String id) {

        return false;
    }

    private static boolean bop(String id) {

        return id.equals("biomesoplenty");
    }

    private static DefinitionKey key(String name) {

        return new DefinitionKey("rtg:placement", "rtg:" + name);
    }

    private static void fails(Runnable operation, String message) {

        try {
            operation.run();
            throw new AssertionError("Expected failure: " + message);
        }
        catch (IllegalStateException exception) {
            check(exception.getMessage().equals(message), "Failure message retained: " + exception.getMessage());
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
