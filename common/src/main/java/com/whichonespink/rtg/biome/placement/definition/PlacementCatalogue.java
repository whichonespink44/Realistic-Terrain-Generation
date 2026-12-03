package com.whichonespink.rtg.biome.placement.definition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.definition.PlacementConditions.Condition;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;

import static com.whichonespink.rtg.biome.placement.definition.PlacementConditions.all;

/**
 * Selects biome candidates from compiled habitat groups and their ordered rules. PlacementCatalogueCompiler
 * validates the authored JSON and orders the rules before generation uses them.
 *
 * <p>The first matching group owns the habitat. Its first allowed matching candidate can then compete with
 * eligible weighted alternatives, using a deterministic score from the region key and definition salts.
 * Alternatives compete within that group, so adding them doesn't increase the group's share of the landscape.
 *
 * <p>Exclusions remove candidates from normal selection and competition. If no allowed candidate wins, the
 * first rejected ordered candidate can still be returned for the biome source to handle after refinements.
 * The catalogue returns compiled candidates and doesn't resolve biome registry entries.
 */
public final class PlacementCatalogue {

    public record Selection(String group, PlacementCandidate candidate) {

    }

    record Rule(int priority, Condition[] conditions, PlacementCandidate candidate) {

        boolean matches(PlacementContext c) {

            return all(conditions, c);
        }
    }

    record Group(String id, int priority, Condition[] conditions, Rule[] candidates, Alternative[] alternatives,
                 long salt) {

    }

    record Alternative(Condition[] conditions, PlacementCandidate candidate, double weight, long salt) {

        String biome() {

            return candidate.biome();
        }
    }

    public boolean hasCompetition() {

        for (var g : groups) {
            if (g.alternatives.length > 0) {
                return true;
            }
        }

        return false;
    }

    private final Set<String> excluded;

    PlacementCatalogue withExclusions(Set<String> excluded) {

        return new PlacementCatalogue(groups, excluded);
    }

    private final Group[] groups;
    private final Map<String, String> families;

    PlacementCatalogue(Group[] groups) {

        this(groups, Set.of());
    }

    private PlacementCatalogue(Group[] groups, Set<String> excluded) {

        this.excluded = Set.copyOf(excluded);
        this.groups = groups;
        var families = new HashMap<String, String>();
        for (var group : groups) {
            for (var candidate : outputs(group)) {
                var previous = families.putIfAbsent(candidate.runtimeBiome(), candidate.family());
                if (previous != null && !previous.equals(candidate.family())) {
                    throw new IllegalArgumentException("Conflicting terrain families for " + candidate.biome());
                }
            }
        }

        this.families = Map.copyOf(families);
    }

    private static List<PlacementCandidate> outputs(Group group) {

        var result = new ArrayList<PlacementCandidate>();
        for (var rule : group.candidates) {
            result.add(rule.candidate);
        }

        for (var rule : group.alternatives) {
            result.add(rule.candidate);
        }

        return result;
    }

    /**
     * Looks up a geographic family by runtime biome ID. Unknown IDs return null.
     */
    public String family(String runtimeBiome) {

        return families.get(runtimeBiome);
    }

    private Group group(PlacementContext c) {

        for (var group : groups) {
            if (all(group.conditions, c)) {
                return group;
            }
        }

        throw new IllegalStateException("Missing placement fallback");
    }

    private PlacementCandidate candidate(Group group, PlacementContext c) {

        PlacementCandidate original = null;
        PlacementCandidate rejected = null;
        for (var rule : group.candidates) {
            if (rule.matches(c)) {
                if (excluded.contains(rule.candidate.biome())) {
                    if (rejected == null) {
                        rejected = rule.candidate;
                    }

                    continue;
                }

                original = rule.candidate;
                break;
            }
        }

        if (group.alternatives.length == 0 && (original != null || rejected != null)) {
            return original != null ? original : rejected;
        }

        long region = c.regionKey();
        double best = original == null ? Double.POSITIVE_INFINITY : race(region, group.salt, 4.0);
        PlacementCandidate winner = original;
        for (var alternative : group.alternatives) {
            if (!excluded.contains(alternative.candidate.biome()) && all(alternative.conditions, c)) {
                double score = race(region, alternative.salt, alternative.weight);
                if (score < best) {
                    best = score;
                    winner = alternative.candidate;
                }
            }
        }

        if (winner != null) {
            return winner;
        }

        if (rejected != null) {

            // The source applies the protected fallback after all refinements.
            return rejected;
        }

        throw new IllegalStateException("Missing candidate fallback for " + group.id);
    }

    private static double race(long region, long salt, double weight) {

        long h = RegionalChoice.mix(region ^ salt);
        double uniform = ((h >>> 11) + 0.5) * 0x1.0p-53;
        return -Math.log(uniform) / weight;
    }

    /**
     * Selects from compiled rules without drawing from a random source. Context inputs may be evaluated lazily.
     */
    public PlacementCandidate select(PlacementContext c) {

        return candidate(group(c), c);
    }

    /**
     * Checks the centre habitat without rerunning the regional competition.
     */
    public boolean eligible(String runtimeBiome, PlacementContext context) {

        if (excluded.contains(BiomeIds.canonical(runtimeBiome))) {
            return false;
        }

        Group habitat = group(context);
        for (Rule rule : habitat.candidates) {
            if (!excluded.contains(rule.candidate.biome()) && rule.matches(context)) {
                if (rule.candidate.runtimeBiome().equals(runtimeBiome)) {
                    return true;
                }

                break;
            }
        }

        for (Alternative alternative : habitat.alternatives) {
            if (alternative.candidate.runtimeBiome().equals(runtimeBiome)
                && all(alternative.conditions, context)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the chosen group alongside its candidate for diagnostics. Ordinary selection skips this wrapper.
     */
    public Selection explain(PlacementContext c) {

        var group = group(c);
        return new Selection(group.id, candidate(group, c));
    }

    public static PlacementCatalogue load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, PlacementCatalogue.class);
        }

        try (var stream = PlacementCatalogue.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing placement resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid placement catalogue " + resource, exception);
        }
    }

    /**
     * Internal authoring format, not yet a supported public datapack/API contract.
     */
    public static PlacementCatalogue parse(Reader reader) {

        return PlacementCatalogueCompiler.compile(reader);
    }
}
