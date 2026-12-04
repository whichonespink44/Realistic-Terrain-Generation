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
        String[] paths = { "elevation", "factor",
            "coast.oceanFloor", "coast.shelfHeight", "coast.oceanAt", "coast.landAt", "profile.plainsHeight",
            "profile.plainsRelief", "profile.mountainHeight", "profile.mountainRelief", "profile.scale" };
        double[] minima = { -.2, .5, -30, 14, -.4, .02, 68, 0, 140, 20, .3 };
        double[] maxima = { .2, 2, 50, 62, -.12, .5, 100, 16, 210, 85, 1.5 };
        GenerationSettings approved;
        try (var input = WorkbenchTerrainControlsTest.class.getResourceAsStream(
            "/data/rtg/baseline_v1/approved_settings.json")) {
            if (input == null) {
                throw new AssertionError("Missing approved settings");
            }

            approved = json.fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), GenerationSettings.class);
        }

        GenerationSettings[] presets = { GenerationSettings.rollingHills(), GenerationSettings.completePreset(), approved };
        int[] counts = { 12, 12 };
        for (int iPreset = 0; iPreset < presets.length; iPreset++) {
            GenerationSettings settings = presets[iPreset];
            var controlDefs = WorkbenchTerrainControls.forSettings(settings);
            check(controlDefs.length == counts[iPreset], "Visible control count");

            for (int i = 0; i < paths.length; i++) {
                var controlDef = controlDefs[i];
                check(controlDef.minimum() == minima[i] && controlDef.maximum() == maxima[i], "Slider limits");
                for (double amount : new double[] { minima[i], maxima[i], (minima[i] + maxima[i]) / 2 }) {
                    JsonObject expected = json.toJsonTree(settings).getAsJsonObject();
                    String[] path = paths[i].split("\\.");
                    JsonObject section = expected;
                    if (path.length == 2) {
                        section = expected.getAsJsonObject(path[0]);
                    }

                    section.addProperty(path[path.length - 1], amount);
                    GenerationSettings edited = controlDef.edit(settings, amount);
                    check(json.toJsonTree(edited).equals(expected), "Only the selected terrain setting changes");
                    check(controlDef.value(edited) == amount, "Slider reads the edited value");
                }
            }

            for (double adjustment : new double[] { -8, 0, 12.5, 20 }) {
                check(settings.withOceanDepthAdjustment(adjustment).equals(
                    WorkbenchTerrainControls.ControlDef.OCEAN_FLOOR.edit(settings, 30 - adjustment)), "Ocean depth uses the same height setting");
                check(settings.withShelfDepthAdjustment(adjustment).equals(
                    WorkbenchTerrainControls.ControlDef.SHELF_HEIGHT.edit(settings, 54 - adjustment)), "Shelf depth uses the same height setting");
            }

            var layout = settings.world().withLandBias(.17).withClimateBreadth(1.3).withContinentalBreadth(1.7);
            var expected = layout.withRiverSpread(10 * Math.log(1.6) / Math.log(2));
            check(WorkbenchTerrainControls.riverSpacingPreset(layout).equals(expected),
                "River preset preserves other world settings and exact calculation");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
