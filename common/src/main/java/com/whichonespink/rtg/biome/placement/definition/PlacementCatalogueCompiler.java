package com.whichonespink.rtg.biome.placement.definition;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;

import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue.Alternative;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue.Group;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue.Rule;

import static com.whichonespink.rtg.biome.placement.definition.PlacementConditions.conditions;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.fields;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.finite;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.id;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.integer;

/**
 * Converts one authored catalogue into the rules and weighted alternatives used by PlacementCatalogue.
 * It validates IDs, families, priorities and weights, then orders groups and candidates by descending priority.
 * Each ordered list must end with an unconditional fallback and can't contain an earlier unconditional rule.
 *
 * <p>Alternatives are sorted by biome ID. Group and alternative salts are derived from their authored IDs
 * for deterministic regional competition. These ordering and salt rules affect biome selection.
 *
 * <p>This compiler checks the catalogue's own structure. PlacementDefinitionCompiler handles stage-specific
 * signal availability and references to the wider biome catalogue.
 */
final class PlacementCatalogueCompiler {

    static PlacementCatalogue compile(Reader reader) {

        var root = JsonParser.parseReader(reader).getAsJsonObject();
        fields(root, "version", "groups");
        if (root.get("version").getAsDouble() != 1) {
            throw new IllegalArgumentException("Unsupported placement version");
        }

        var groups = new ArrayList<Group>();
        var ids = new HashSet<String>();
        var priorities = new HashSet<Integer>();
        for (var element : root.getAsJsonArray("groups")) {
            var object = element.getAsJsonObject();
            fields(object, "id", "priority", "when", "candidates", "alternatives");
            String id = id(object.get("id").getAsString());
            int priority = integer(object.get("priority"));
            if (!ids.add(id) || !priorities.add(priority)) {
                throw new IllegalArgumentException("Duplicate group ID/priority: " + id);
            }

            var rules = new ArrayList<Rule>();
            var rulePriorities = new HashSet<Integer>();
            var biomes = new HashSet<String>();
            for (var entry : object.getAsJsonArray("candidates")) {
                var rule = entry.getAsJsonObject();
                fields(rule, "biome", "family", "priority", "when");
                String biome = id(rule.get("biome").getAsString());
                String family = rule.get("family").getAsString();
                int rank = integer(rule.get("priority"));
                if (!rulePriorities.add(rank) || !biomes.add(biome)) {
                    throw new IllegalArgumentException("Duplicate candidate/priority in " + id);
                }

                // Runtime comparisons use short vanilla IDs. Other namespaces remain intact.
                var output = PlacementCandidate.of(biome, family);
                rules.add(new Rule(rank, conditions(rule), output));
            }

            rules.sort(Comparator.comparingInt(Rule::priority).reversed());
            if (rules.isEmpty() || rules.getLast().conditions().length != 0) {
                throw new IllegalArgumentException("Group needs an unconditional lowest-priority candidate: " + id);
            }

            for (int i = 0; i < rules.size() - 1; i++) {
                if (rules.get(i).conditions().length == 0) {
                    throw new IllegalArgumentException("Unreachable candidates after unconditional rule: " + id);
                }
            }

            var alternatives = new ArrayList<Alternative>();
            if (object.has("alternatives")) {
                for (var entry : object.getAsJsonArray("alternatives")) {
                    var json = entry.getAsJsonObject();
                    fields(json, "biome", "family", "weight", "when");
                    var output = PlacementCandidate.of(json.get("biome").getAsString(), json.get("family").getAsString());
                    if (!biomes.add(output.biome())) {
                        throw new IllegalArgumentException("Duplicate alternative in " + id);
                    }

                    double weight = finite(json.get("weight").getAsDouble());
                    if (weight <= 0 || weight > 1000) {
                        throw new IllegalArgumentException("Alternative weight must be in (0,1000]");
                    }

                    alternatives.add(new Alternative(conditions(json), output, weight, salt(output.biome())));
                }
            }

            alternatives.sort(Comparator.comparing(Alternative::biome));
            groups.add(new Group(id, priority, conditions(object), rules.toArray(Rule[]::new),
                alternatives.toArray(Alternative[]::new), salt(id)));
        }

        groups.sort(Comparator.comparingInt(Group::priority).reversed());
        if (groups.isEmpty() || groups.getLast().conditions().length != 0) {
            throw new IllegalArgumentException("Catalogue needs an unconditional lowest-priority group");
        }

        for (int i = 0; i < groups.size() - 1; i++) {
            if (groups.get(i).conditions().length == 0) {
                throw new IllegalArgumentException("Unreachable groups after unconditional group");
            }
        }

        return new PlacementCatalogue(groups.toArray(Group[]::new));
    }

    private static long salt(String id) {

        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < id.length(); i++) {
            h ^= id.charAt(i);
            h *= 0x100000001b3L;
        }

        return h;
    }

    private PlacementCatalogueCompiler() {

    }
}
