package com.whichonespink.rtg.biome.placement.definition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Routes initial land selection through compiled yes-or-no branches to a stored biome candidate and reason.
 * InitialBiomeSelection supplies the terrain inputs. Branches use the same condition language as placement
 * catalogues, but follow explicit paths rather than priority lists or regional competition.
 *
 * <p>Parsing builds both sides of every branch and limits tree depth and size. Runtime selection evaluates
 * conditions only along the chosen path and returns the leaf's existing outcome. The candidate's family and
 * reason belong to that leaf, so different routes can describe different roles for the same biome.
 *
 * <p>This is an internal authoring format, not a version-stable public configuration or mod API contract.
 */
public final class PlacementDecisionTree {

    public record Outcome(PlacementCandidate candidate, String reason) {

    }

    private sealed interface Node permits Branch, Leaf {

        Outcome select(PlacementContext context);
    }

    private record Branch(PlacementConditions.Condition[] conditions, Node yes, Node no) implements Node {

        public Outcome select(PlacementContext context) {

            return (PlacementConditions.all(conditions, context) ? yes : no).select(context);
        }
    }

    private record Leaf(Outcome outcome) implements Node {

        public Outcome select(PlacementContext context) {

            return outcome;
        }
    }

    private final Node root;

    private PlacementDecisionTree(Node root) {

        this.root = root;
    }

    public Outcome select(PlacementContext context) {

        return root.select(context);
    }

    public static PlacementDecisionTree load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, PlacementDecisionTree.class);
        }

        try (var stream = PlacementDecisionTree.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing routing resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid routing definition " + resource, exception);
        }
    }

    public static PlacementDecisionTree parse(Reader reader) {

        var object = JsonParser.parseReader(reader).getAsJsonObject();
        PlacementJson.fields(object, "version", "id", "root");
        if (object.get("version").getAsDouble() != 1) {
            throw new IllegalArgumentException("Unsupported routing version");
        }

        PlacementJson.id(object.get("id").getAsString());
        return new PlacementDecisionTree(node(object.getAsJsonObject("root"), 0, new int[]{0}));
    }

    private static Node node(JsonObject object, int depth, int[] count) {

        if (depth > 32 || ++count[0] > 2048) {
            throw new IllegalArgumentException("Routing definition too large/deep");
        }

        if (object.has("when")) {
            PlacementJson.fields(object, "when", "then", "otherwise");
            var conditions = PlacementConditions.conditions(object);
            if (conditions.length == 0) {
                throw new IllegalArgumentException("Routing branch needs conditions");
            }

            return new Branch(conditions, node(object.getAsJsonObject("then"), depth + 1, count),
                node(object.getAsJsonObject("otherwise"), depth + 1, count));
        }

        PlacementJson.fields(object, "biome", "family", "reason");
        var output = PlacementCandidate.of(object.get("biome").getAsString(), object.get("family").getAsString());
        String reason = object.get("reason").getAsString();
        if (reason.isBlank()) {
            throw new IllegalArgumentException("Routing outcome needs a reason");
        }

        return new Leaf(new Outcome(output, reason));
    }
}
