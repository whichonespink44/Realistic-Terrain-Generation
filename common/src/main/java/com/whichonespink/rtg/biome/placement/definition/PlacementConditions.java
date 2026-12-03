package com.whichonespink.rtg.biome.placement.definition;

import java.util.ArrayList;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.fields;
import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.finite;

/**
 * Parses and evaluates the condition language shared by placement catalogues, eligibility gates and routing
 * trees. Conditions compare stage signals with fixed thresholds or thresholds relative to another signal.
 * Nested any_of and all_of groups combine those comparisons.
 *
 * <p>Condition lists retain their authored order and stop as soon as the result is known. Context values can
 * perform lazy terrain queries, so this order also determines which inputs are requested. An empty outer
 * condition list matches unconditionally, while parsed nested groups must contain at least one condition.
 *
 * <p>Parsing checks condition structure, recognised signal names and finite numeric values. Whether a signal
 * is available in a particular stage is checked separately by PlacementDefinitionCompiler.
 */
public final class PlacementConditions {

    enum Operator {LT, LE, GT, GE}

    public interface Condition {

        boolean matches(PlacementContext c);
    }

    /**
     * A signal threshold, optionally offset by a scaled second signal. The relative input is evaluated first.
     */
    record Comparison(PlacementContext.Signal signal, Operator operator, double constant,
                      PlacementContext.Signal relativeTo, double multiplier) implements Condition {

        public boolean matches(PlacementContext c) {

            double right = relativeTo == null ? constant : constant + multiplier * c.value(relativeTo);
            double left = c.value(signal);
            return switch (operator) {
                case LT -> left < right;
                case LE -> left <= right;
                case GT -> left > right;
                case GE -> left >= right;
            };
        }
    }

    private record Junction(boolean any, Condition[] children) implements Condition {

        public boolean matches(PlacementContext c) {

            for (var child : children) {
                if (child.matches(c) == any) {
                    return any;
                }
            }

            return !any;
        }
    }

    public static boolean all(Condition[] conditions, PlacementContext c) {

        for (var condition : conditions) {
            if (!condition.matches(c)) {
                return false;
            }
        }

        return true;
    }

    public static Condition[] conditions(JsonObject object) {

        return conditions(object.getAsJsonArray("when"), 0);
    }

    private static Condition[] conditions(JsonArray array, int depth) {

        if (depth > 16) {
            throw new IllegalArgumentException("Placement predicates nested too deeply");
        }

        var conditions = new ArrayList<Condition>();
        for (var element : array) {
            var json = element.getAsJsonObject();
            if (json.has("any_of") || json.has("all_of")) {
                String key = json.has("any_of") ? "any_of" : "all_of";
                fields(json, key);
                var children = conditions(json.getAsJsonArray(key), depth + 1);
                if (children.length == 0) {
                    throw new IllegalArgumentException("Empty " + key + " predicate");
                }

                conditions.add(new Junction(key.equals("any_of"), children));
                continue;
            }

            fields(json, "signal", "operator", "value", "relative_to", "multiplier");
            var signal = signal(json.get("signal").getAsString());
            var operator = Operator.valueOf(json.get("operator").getAsString().toUpperCase(Locale.ROOT));
            double constant = finite(json.get("value").getAsDouble());
            PlacementContext.Signal relative = json.has("relative_to") ? signal(
                json.get("relative_to").getAsString()) : null;
            if (json.has("multiplier") != (relative != null)) {
                throw new IllegalArgumentException("relative_to and multiplier must occur together");
            }

            double multiplier = relative == null ? 0 : finite(json.get("multiplier").getAsDouble());
            conditions.add(new Comparison(signal, operator, constant, relative, multiplier));
        }

        return conditions.toArray(Condition[]::new);
    }

    public static PlacementContext.Signal signal(String name) {

        return PlacementContext.Signal.valueOf(name.toUpperCase(Locale.ROOT));
    }

    private PlacementConditions() {

    }
}
