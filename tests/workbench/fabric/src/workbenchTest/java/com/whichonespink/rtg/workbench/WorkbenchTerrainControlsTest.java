package com.whichonespink.rtg.workbench;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.editor.terrain.WorkbenchTerrainControls;

/**
 * Checks the terrain editor's control mapping and setting conversions.
 *
 * <p>Preset and approved-resource fixtures verify visible control order, ranges and round trips
 * between controls and settings. Each edit is compared with an independently changed JSON field
 * to ensure unrelated authoring values stay intact.</p>
 */
final class WorkbenchTerrainControlsTest {

    private WorkbenchTerrainControlsTest() {

    }

    static void run() throws Exception {

        Gson json = new Gson();
        String[] paths = {"elevation", "factor", "jaggedness", "hills.strength", "hills.scale",
            "hills.height", "hills.relief", "hills.inlandFull", "hills.coastSmoothing", "hills.coastElevation",
            "coast.oceanFloor", "coast.shelfHeight", "coast.oceanAt", "coast.landAt", "profile.plainsHeight",
            "profile.plainsRelief", "profile.mountainHeight", "profile.mountainRelief", "profile.scale"};
        double[] minima = {-.2, .5, 0, 0, .5, 75, 0, .05, 0, 0, -30, 14, -.4, .02, 68, 0, 140, 20, .3};
        double[] maxima = {.2, 2, 2, 1, 3, 140, 60, .5, 1, 1, 50, 62, -.12, .5, 100, 16, 210, 85, 1.5};
        GenerationSettings approved;
        try (var input = WorkbenchTerrainControlsTest.class.getResourceAsStream(
            "/data/rtg/baseline_v1/approved_settings.json")) {
            if (input == null) {
                throw new AssertionError("Missing approved settings");
            }

            approved = json.fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), GenerationSettings.class);
        }

        GenerationSettings[] presets = {GenerationSettings.defaults(), GenerationSettings.rollingHills(),
            GenerationSettings.customTerrainPreset(), GenerationSettings.profilesPreset(),
            GenerationSettings.completePreset(), approved};
        int[] counts = {10, 10, 7, 12, 12, 12};
        for (int preset = 0; preset < presets.length; preset++) {
            GenerationSettings settings = presets[preset];
            check(WorkbenchTerrainControls.controlCount(settings) == counts[preset], "Visible control count");
            for (int position = 0; position < counts[preset]; position++) {
                int expected = position;
                if (preset >= 2 && position >= 3) {
                    expected += 7;
                }

                check(WorkbenchTerrainControls.controlIndex(settings, position) == expected, "Control order");
            }

            for (int i = 0; i < paths.length; i++) {
                check(minimum(i) == minima[i] && maximum(i) == maxima[i], "Slider limits");
                for (double amount : new double[]{minima[i], maxima[i], (minima[i] + maxima[i]) / 2}) {
                    JsonObject expected = json.toJsonTree(settings).getAsJsonObject();
                    String[] path = paths[i].split("\\.");
                    JsonObject section = expected;
                    if (path.length == 2) {
                        section = expected.getAsJsonObject(path[0]);
                    }

                    section.addProperty(path[path.length - 1], amount);
                    GenerationSettings edited = edit(settings, i, amount);
                    check(json.toJsonTree(edited).equals(expected), "Only the selected terrain setting changes");
                    check(value(edited, i) == amount, "Slider reads the edited value");
                }
            }

            for (double adjustment : new double[]{-8, 0, 12.5, 20}) {
                check(settings.withOceanDepthAdjustment(adjustment).equals(
                    edit(settings, 10, 30 - adjustment)), "Ocean depth uses the same height setting");
                check(settings.withShelfDepthAdjustment(adjustment).equals(
                    edit(settings, 11, 54 - adjustment)), "Shelf depth uses the same height setting");
            }

            var layout = settings.world().withLandBias(.17).withClimateBreadth(1.3).withContinentalBreadth(1.7);
            var expected = layout.withRiverSpread(10 * Math.log(1.6) / Math.log(2));
            check(WorkbenchTerrainControls.riverSpacingPreset(layout).equals(expected),
                "River preset preserves other world settings and exact calculation");
        }
    }

    private static double minimum(int index) {

        return WorkbenchTerrainControls.minimum(index);
    }

    private static double maximum(int index) {

        return WorkbenchTerrainControls.maximum(index);
    }

    private static double value(GenerationSettings settings, int index) {

        return WorkbenchTerrainControls.value(settings, index);
    }

    private static GenerationSettings edit(GenerationSettings settings, int index, double value) {

        return WorkbenchTerrainControls.edit(settings, index, value);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
