package com.whichonespink.rtg.workbench;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.workbench.world.WorkbenchDataPack;

/**
 * Checks density-function references written into Workbench data packs.
 *
 * <p>Temporary pack output covers worlds with and without a baseline generation ID. Assertions
 * verify that density references receive the required prefix while noise IDs stay shared and
 * source JSON remains unchanged. The generated pack isn't loaded into a running world here.</p>
 */
final class WorkbenchPackTest {

    static void run() throws Exception {

        Path parent = Path.of("build/workbench-pack-checks");
        Files.createDirectories(parent);
        Path root = Files.createTempDirectory(parent, "references-");
        var write = WorkbenchDataPack.class.getDeclaredMethod("write", Path.class, Path.class, JsonElement.class);
        write.setAccessible(true);
        for (boolean baseline : new boolean[]{false, true}) {
            if (baseline) {
                Files.createDirectories(root.resolve("rtg"));
                Files.writeString(root.resolve("rtg/generation-id"), "baseline_v1");
            }

            for (String name : List.of("uplands", "slope_folds", "contour_detail", "escarpment")) {
                JsonObject input = JsonParser.parseString("""
                    {"type":"minecraft:add","argument1":"rtg:terrain/base/uplift",
                     "argument2":{"type":"minecraft:noise","noise":"rtg:terrain/NOISE",
                                  "xz_scale":1.0,"y_scale":0.0},
                     "nested":["rtg:terrain/base/slope_folds",{"noise":"minecraft:temperature"}]}
                    """.replace("NOISE", name)).getAsJsonObject();
                var original = input.deepCopy();
                Path target = root.resolve("datapacks/rtg-workbench/data/rtg/worldgen/density_function/terrain/"
                    + name + ".json");
                write.invoke(null, root, target, input);
                String prefix = baseline ? "baseline_v1/" : "";
                Path output = root.resolve("datapacks/rtg-workbench/data/rtg/worldgen/density_function/"
                    + prefix + "terrain/" + name + ".json");
                var actual = JsonParser.parseString(Files.readString(output)).getAsJsonObject();
                var expected = original.deepCopy();
                if (baseline) {
                    expected.addProperty("argument1", "rtg:baseline_v1/terrain/base/uplift");
                    expected.getAsJsonArray("nested").set(0,
                        new JsonPrimitive("rtg:baseline_v1/terrain/base/slope_folds"));
                }

                check(actual.equals(expected), "Density references change but noise IDs remain shared: " + name);
                check(input.equals(original), "Pack writing leaves source JSON unchanged");
            }
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
