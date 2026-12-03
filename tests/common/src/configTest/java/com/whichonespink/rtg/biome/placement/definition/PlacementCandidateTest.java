package com.whichonespink.rtg.biome.placement.definition;

import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;

import com.google.gson.Gson;

/**
 * Checks placement candidate identity, validation and runtime biome IDs.
 *
 * <p>Equality, hashing and serialization assertions protect candidates used in vote collections.
 * Catalogue and decision-tree fixtures verify that compiled selections reuse their candidates
 * and preserve diagnostic information.</p>
 */
public final class PlacementCandidateTest {

    public static void run() {

        for (String family : List.of("L", "U", "H", "M", "P", "D", "W", "R", "C", "S", "O", "I", "V")) {
            var vanilla = PlacementCandidate.of("minecraft:plains", family);
            check(vanilla.biome().equals("minecraft:plains") && vanilla.family().equals(family)
                && vanilla.runtimeBiome().equals("plains"), "Vanilla candidate components");
            var modded = PlacementCandidate.of("test:folder/biome", family);
            check(modded.biome().equals("test:folder/biome") && modded.family().equals(family)
                && modded.runtimeBiome().equals("test:folder/biome"), "Mod candidate components");
        }

        invalid("invalid", "invalid", "Unknown terrain family invalid");
        invalid("plains", "L", "Expected namespaced ID: plains");
        invalid("Minecraft:plains", "L", "Expected namespaced ID: Minecraft:plains");
        var first = PlacementCandidate.of("minecraft:plains", "L");
        var equal = PlacementCandidate.of("minecraft:plains", "L");
        var otherFamily = PlacementCandidate.of("minecraft:plains", "U");
        var otherRuntime = new PlacementCandidate("minecraft:plains", "L", "minecraft:plains");
        check(first.equals(equal) && first.hashCode() == equal.hashCode(), "Equal candidates share hash codes");
        check(!first.equals(otherFamily) && !first.equals(otherRuntime), "All components participate in equality");
        var votes = new LinkedHashMap<PlacementCandidate, Integer>();
        votes.put(first, 1);
        votes.put(otherFamily, 1);
        votes.put(equal, votes.getOrDefault(equal, 0) + 1);
        check(votes.size() == 2 && votes.get(first) == 2, "Equivalent candidates combine votes");
        check(votes.keySet().iterator().next() == first, "Combining votes retains first insertion order");
        check(new Gson().toJson(first).equals(
                "{\"biome\":\"minecraft:plains\",\"family\":\"L\",\"runtimeBiome\":\"plains\"}"),
            "Candidate trace fields and order");

        var catalogue = PlacementCatalogue.parse(new StringReader("""
            {"version":1,"groups":[{"id":"test:group","priority":0,"when":[],"candidates":[
              {"biome":"minecraft:plains","family":"L","priority":0,"when":[]}]}]}
            """));
        check(catalogue.select(null).equals(first), "Catalogue compiles the same candidate");
        check(catalogue.select(null) == catalogue.select(null), "Catalogue reuses compiled candidates");
        check(catalogue.explain(null).group().equals("test:group"), "Catalogue explanation retains group ID");
        var tree = PlacementDecisionTree.parse(new StringReader("""
            {"version":1,"id":"test:tree","root":
              {"biome":"minecraft:plains","family":"L","reason":"test_leaf"}}
            """));
        check(tree.select(null).candidate().equals(first), "Decision tree compiles the same candidate");
        check(tree.select(null) == tree.select(null), "Decision tree reuses its compiled outcome");
        check(tree.select(null).reason().equals("test_leaf"), "Decision tree retains diagnostic reason");
    }

    private static void invalid(String biome, String family, String message) {

        try {
            PlacementCandidate.of(biome, family);
            throw new AssertionError("Invalid candidate accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals(message), "Candidate validation order and message");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
