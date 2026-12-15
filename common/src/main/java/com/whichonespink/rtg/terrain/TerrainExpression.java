package com.whichonespink.rtg.terrain;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.generation.noise.SmoothBinaryOperation;
import com.whichonespink.rtg.generation.noise.SmoothUnaryOperation;
import com.whichonespink.rtg.generation.settings.GenerationSettings.CliffHeights;
import com.whichonespink.rtg.terrain.noise.CoastalCliffDensity;

/**
 * An expression used to describe terrain calculations and shared geographic influences.
 *
 * <p>The same expression can be evaluated against {@link TerrainSignals} for biome selection or written
 * as density-function JSON for Minecraft. {@link TerrainMasks} uses this to keep its sampled influences
 * and generated terrain definitions together, rather than maintaining two versions of each formula.
 * {@link TerrainBuilder} also uses expressions to assemble the wider terrain function graph.
 *
 * <p>Direct evaluation only supports arithmetic and geographic signals. Resource references and
 * bank-approach expressions can be written as JSON, but can't be evaluated from TerrainSignals alone.
 * Expression order matters: rearranging equivalent-looking arithmetic can change floating-point results.
 */
record TerrainExpression(String op, double number, String id, TerrainExpression a, TerrainExpression b, double upper,
                         CliffHeights cliffs) {

    TerrainExpression(String op, double number, String id, TerrainExpression a, TerrainExpression b, double upper) {

        this(op, number, id, a, b, upper, null);
    }

    TerrainExpression(String op, double number, String id, TerrainExpression a, TerrainExpression b) {

        this(op, number, id, a, b, (op.equals("bounded") || op.equals("smooth")) ? Double.parseDouble(id) : 0);
    }

    double eval(TerrainSignals s) {

        return switch (op) {
            case "constant" -> number;
            case "coastal_cliff" ->
                CoastalCliffDensity.height(a.eval(s), b.eval(s), s.w(), number, cliffs.minimum(), cliffs.maximum());
            case "signal" -> switch (id) {
                case "c" -> s.c();
                case "e" -> s.e();
                case "t" -> s.t();
                case "h" -> s.h();
                case "r" -> s.river();
                case "l" -> s.lake();
                case "w" -> s.w();
                default -> throw new IllegalStateException(op + "[" + id + "]");
            };
            case "add" -> a.eval(s) + b.eval(s);
            case "mul" -> a.eval(s) * b.eval(s);
            case "min" -> Math.min(a.eval(s), b.eval(s));
            case "max" -> Math.max(a.eval(s), b.eval(s));
            case "smin" -> SmoothBinaryOperation.compute(SmoothBinaryOperation.Type.SMOOTH_MIN, a.eval(s), b.eval(s), number);
            case "smax" -> SmoothBinaryOperation.compute(SmoothBinaryOperation.Type.SMOOTH_MAX, a.eval(s), b.eval(s), number);
            case "sabs" -> SmoothUnaryOperation.compute(SmoothUnaryOperation.Type.SMOOTH_ABS, a.eval(s), number);
            case "bounded" -> Math.clamp(a.eval(s), number, upper);
            case "smooth" -> ProfileSignals.smooth(number, upper, a.eval(s));
            case "clamp" -> Math.clamp(a.eval(s), 0, 1);
            case "abs" -> Math.abs(a.eval(s));
            default -> throw new IllegalStateException(op);
        };
    }

    JsonElement json() {

        if (op.equals("constant")) {
            return new JsonPrimitive(number);
        }

        if (op.equals("signal")) {
            return new JsonPrimitive(switch (id) {
                case "c" -> "rtg:terrain/base/continents";
                case "e" -> "rtg:terrain/complete/region";
                case "l" -> "rtg:terrain/complete/lake_noise";
                case "r" -> "rtg:terrain/complete/river_signal";
                case "t" -> "rtg:terrain/complete/temperature";
                case "h" -> "rtg:terrain/complete/humidity";
                case "w" -> "rtg:terrain/base/ridges";
                default -> throw new IllegalStateException(op + "[" + id + "]");
            });
        }

        if (op.equals("reference")) {
            return new JsonPrimitive(id);
        }

        if (op.equals("coastal_cliff")) {
            var json = new JsonObject();
            json.addProperty("type", "rtg:coastal_cliff");
            json.add("variation", signal("w").json());
            json.addProperty("sea_level", number);
            json.addProperty("minimum_height", cliffs.minimum());
            json.addProperty("maximum_height", cliffs.maximum());
            json.add("height", a.json());
            json.add("strength", b.json());
            return json;
        }

        if (op.equals("bank_approach")) {
            var json = new JsonObject();
            json.addProperty("type", "rtg:bank_approach");
            json.add("distance", a.json());
            json.add("relief", b.json());
            return json;
        }

        if (op.equals("bounded")) {
            var j = new JsonObject();
            j.addProperty("type", "minecraft:clamp");
            j.add("input", a.json());
            j.addProperty("min", number);
            j.addProperty("max", upper);
            return j;
        }

        if (op.equals("smooth")) {
            var points = new JsonArray();
            for (int i = 0; i < 2; i++) {
                var point = new JsonObject();
                point.addProperty("location", i == 0 ? number : upper);
                point.addProperty("value", i);
                point.addProperty("derivative", 0);
                points.add(point);
            }

            var spline = new JsonObject();
            spline.add("coordinate", a.json());
            spline.add("points", points);
            var function = new JsonObject();
            function.addProperty("type", "minecraft:spline");
            function.add("spline", spline);
            return function;
        }

        if (op.equals("smin")) {
            var j = new JsonObject();
            j.addProperty("type", "rtg:smooth_min");
            j.add("left", a.json());
            j.add("right", b.json());
            j.addProperty("factor", number);
            return j;
        }

        if (op.equals("smax")) {
            var j = new JsonObject();
            j.addProperty("type", "rtg:smooth_max");
            j.add("left", a.json());
            j.add("right", b.json());
            j.addProperty("factor", number);
            return j;
        }

        if (op.equals("sabs")) {
            var j = new JsonObject();
            j.addProperty("type", "rtg:smooth_abs");
            j.add("input", a.json());
            j.addProperty("factor", number);
            return j;
        }

        var j = new JsonObject();
        j.addProperty("type", "minecraft:" + op);
        if (op.equals("clamp")) {
            j.add("input", a.json());
            j.addProperty("min", 0);
            j.addProperty("max", 1);
        }
        else if (op.equals("abs")) {
            j.add("argument", a.json());
        }
        else {
            j.add("argument1", a.json());
            j.add("argument2", b.json());
        }

        return j;
    }

    static TerrainExpression constant(double value) {

        return new TerrainExpression("constant", value, null, null, null);
    }

    static TerrainExpression signal(String id) {

        return new TerrainExpression("signal", 0, id, null, null);
    }

    static TerrainExpression ref(String id) {

        return new TerrainExpression("reference", 0, id, null, null);
    }

    static TerrainExpression binaryOperation(String operator, TerrainExpression left, TerrainExpression right) {

        return new TerrainExpression(operator, 0, null, left, right);
    }

    static TerrainExpression smin(TerrainExpression left, TerrainExpression right, double factor) {

        return new TerrainExpression("smin", factor, null, left, right);
    }

    static TerrainExpression smax(TerrainExpression left, TerrainExpression right, double factor) {

        return new TerrainExpression("smax", factor, null, left, right);
    }

    static TerrainExpression add(TerrainExpression a, TerrainExpression b) {

        return binaryOperation("add", a, b);
    }

    static TerrainExpression mul(TerrainExpression a, TerrainExpression b) {

        return binaryOperation("mul", a, b);
    }

    static TerrainExpression inv(TerrainExpression a) {

        return add(constant(1), mul(constant(-1), a));
    }

    static TerrainExpression abs(TerrainExpression a) {

        return binaryOperation("abs", a, null);
    }

    static TerrainExpression sabs(TerrainExpression a, double factor) {

        return new TerrainExpression("sabs", factor, null, a, null);
    }

    static TerrainExpression smooth(double lo, double hi, TerrainExpression a) {

        return new TerrainExpression("smooth", lo, Double.toString(hi), a, null);
    }

    static TerrainExpression blend(TerrainExpression a, TerrainExpression b, TerrainExpression w) {

        return add(mul(inv(w), a), mul(w, b));
    }

}
