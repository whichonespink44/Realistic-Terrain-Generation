package com.whichonespink.rtg.biome.placement.definition;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Checks placement condition parsing, comparisons and evaluation order.
 *
 * <p>Recording contexts verify signal reads, repeated reads and short-circuiting through nested
 * conditions. Boundary and malformed-input fixtures protect numeric comparisons, nesting limits
 * and validation messages without sampling terrain.</p>
 */
public final class PlacementConditionsTest {

    public static void run() {

        for (String operator : List.of("lt", "le", "gt", "ge")) {
            for (double value : new double[]{Math.nextDown(.5), .5, Math.nextUp(.5)}) {
                boolean expected = switch (operator) {
                    case "lt" -> value < .5;
                    case "le" -> value <= .5;
                    case "gt" -> value > .5;
                    default -> value >= .5;
                };
                var context = new Context(value, 0);
                check(evaluate("[{signal:'temperature',operator:'" + operator + "',value:0.5}]", context)
                    == expected, "Comparison boundary: " + operator);
                check(context.reads.equals(List.of(PlacementContext.Signal.TEMPERATURE)), "One signal read");
            }
        }

        var context = new Context(0, 1.0000000000000002);
        check(evaluate("[{signal:'temperature',operator:'ge',value:-1.0000000000000004,"
                + "relative_to:'humidity',multiplier:1.0000000000000002}]", context),
            "Relative arithmetic uses separate multiplication and addition, not fused arithmetic");
        check(context.reads.equals(List.of(PlacementContext.Signal.HUMIDITY, PlacementContext.Signal.TEMPERATURE)),
            "Relative signal is read before left signal");
        context = new Context(1, 0);
        check(evaluate("[{signal:'temperature',operator:'ge',value:0,"
            + "relative_to:'temperature',multiplier:1}]", context), "Same-signal relative comparison");
        check(context.reads.size() == 2, "Repeated signal reads are retained");

        String yes = "{signal:'temperature',operator:'gt',value:0}";
        String no = "{signal:'temperature',operator:'lt',value:0}";
        String forbidden = "{signal:'slope',operator:'gt',value:0}";
        context = new Context(1, 0);
        check(!evaluate("[" + no + "," + forbidden + "]", context), "Top-level AND short-circuits");
        context = new Context(1, 0);
        check(evaluate("[{any_of:[" + yes + "," + forbidden + "]}]", context), "OR short-circuits");
        context = new Context(1, 0);
        check(!evaluate("[{all_of:[" + no + "," + forbidden + "]}]", context), "Nested AND short-circuits");
        context = new Context(1, 0);
        check(evaluate("[{any_of:[" + no + ",{all_of:[" + yes + "," + yes + "]}]}]", context),
            "Nested conditions evaluate in order");
        check(context.reads.size() == 3, "Nested branches read only reached conditions");
        context = new Context(1, 0);
        check(evaluate("[]", context) && context.reads.isEmpty(), "Empty top-level conditions succeed without reads");
        check(evaluate("[{signal:'TeMpErAtUrE',operator:'Ge',value:1}]", new Context(1, 0)),
            "Signal and operator case handling retained");

        invalid("[{any_of:[]}]", "Empty any_of predicate");
        invalid("[{all_of:[]}]", "Empty all_of predicate");
        invalid("[{any_of:[],all_of:[]}]", "Unknown placement field: all_of");
        invalid("[{signal:'temperature',operator:'gt',value:0,relative_to:'humidity'}]",
            "relative_to and multiplier must occur together");
        invalid("[{signal:'temperature',operator:'gt',value:0,multiplier:2}]",
            "relative_to and multiplier must occur together");
        invalid("[{signal:'temperature',operator:'gt',value:1e999}]", "Non-finite threshold");
        invalid("[{signal:'temperature',operator:'gt',value:0,relative_to:'humidity',multiplier:1e999}]",
            "Non-finite threshold");
        invalid("[{unexpected:0,signal:'missing',operator:'gt',value:0}]",
            "Unknown placement field: unexpected");
        var nested = JsonParser.parseString("[" + yes + "]").getAsJsonArray();
        for (int depth = 0; depth < 16; depth++) {
            nested = wrap(nested);
        }

        check(evaluate(nested.toString(), new Context(1, 0)), "Sixteen nested junctions accepted");
        invalid(wrap(nested).toString(), "Placement predicates nested too deeply");
    }

    private static JsonArray wrap(JsonArray children) {

        var junction = new JsonObject();
        junction.add("all_of", children);
        var result = new JsonArray();
        result.add(junction);
        return result;
    }

    private static boolean evaluate(String json, Context context) {

        var object = new JsonObject();
        object.add("when", JsonParser.parseString(json));
        return PlacementConditions.all(PlacementConditions.conditions(object), context);
    }

    private static void invalid(String json, String message) {

        try {
            evaluate(json, new Context(0, 0));
            throw new AssertionError("Invalid condition accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals(message), "Validation error: " + exception.getMessage());
        }
    }

    private static final class Context implements PlacementContext {

        private final double temperature;
        private final double humidity;
        private final List<Signal> reads = new ArrayList<>();

        private Context(double temperature, double humidity) {

            this.temperature = temperature;
            this.humidity = humidity;
        }

        @Override
        public double value(Signal signal) {

            reads.add(signal);
            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                default -> throw new AssertionError("Unexpected signal read: " + signal);
            };
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
