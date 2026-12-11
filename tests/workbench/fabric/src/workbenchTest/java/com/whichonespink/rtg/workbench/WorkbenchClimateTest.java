package com.whichonespink.rtg.workbench;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import com.whichonespink.rtg.test.CheckReport;
import com.whichonespink.rtg.workbench.colour.LiveColourInputTest;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSessionTest;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditorsTest;
import com.whichonespink.rtg.workbench.editor.colour.ColourEditorTest;
import com.whichonespink.rtg.workbench.editor.decoration.NativeDecorationEditorsTest;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditorTest;
import com.whichonespink.rtg.workbench.map.DecorationMapOverlayTest;
import com.whichonespink.rtg.workbench.nursery.TreePresetLibraryTest;
import com.whichonespink.rtg.workbench.settings.WorkbenchSettingsMirrorTest;
import com.whichonespink.rtg.workbench.world.WorkbenchDataPack;

/**
 * Runs the standalone Workbench checks and verifies biome climate overrides.
 *
 * <p>Vanilla biome resource fixtures confirm that supported overrides change only temperature
 * and leave shared input JSON untouched. The entry point then runs pack, terrain-control,
 * regeneration and editor checks. It doesn't launch the client or open a test world.</p>
 */
public final class WorkbenchClimateTest {

    public static void main(String[] args) throws Exception {

        var field = FabricLauncherBase.class.getDeclaredField("launcher");
        field.setAccessible(true);
        Object previous = field.get(null);
        var launcher = Proxy.newProxyInstance(FabricLauncher.class.getClassLoader(),
            new Class<?>[]{FabricLauncher.class}, WorkbenchClimateTest::launcherCall);
        field.set(null, launcher);
        try {
            runChecks(args);
        }
        finally {
            field.set(null, previous);
        }
    }

    private static Object launcherCall(Object proxy, Method method, Object[] args) {

        if (method.getName().equals("isDevelopment")) {
            return false;
        }

        throw new AssertionError("Unexpected launcher call: " + method.getName());
    }

    private static void runChecks(String[] args) throws Exception {

        CheckReport report = new CheckReport("Workbench climate and editors",
            Path.of(System.getProperty("rtg.tests.html", "build/reports/workbench-climate/index.html")),
            Path.of(System.getProperty("rtg.tests.xml", "build/test-results/workbench-climate/TEST.xml")),
            List.of("Biome climate fixtures", "Unsupported biome validation", "Settings mirroring", "Pack export",
                "Terrain controls", "World regeneration", "Editing session", "Editor controls", "Colour editor",
                "Tree preset library", "Recipe editor", "Regional scouting overlay", "Inherited decoration editors"));
        try {
            report.start("Biome climate fixtures");
            for (String name : List.of("windswept_hills", "windswept_gravelly_hills", "windswept_forest",
                "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "stony_shore")) {
                JsonObject vanilla;
                try (var input = WorkbenchClimateTest.class.getResourceAsStream(
                    "/data/minecraft/worldgen/biome/" + name + ".json")) {
                    if (input == null) {
                        throw new AssertionError("Missing vanilla fixture: " + name);
                    }

                    vanilla = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                }

                check(override(name, false).equals(vanilla), "Original vanilla JSON: " + name);
                var expected = vanilla.deepCopy();
                expected.addProperty("temperature", .5);
                check(override(name, true).equals(expected), "Only temperature changes: " + name);
                check(override(name, false).equals(vanilla), "Calls do not mutate shared JSON: " + name);
            }

            report.passed();

            report.start("Unsupported biome validation");
            try {
                override("plains", true);
                throw new AssertionError("Unsupported biome accepted");
            }
            catch (IllegalArgumentException expected) {
                check(expected.getMessage().equals("Not a climate override: plains"), "Validation message retained");
            }

            report.passed();

            report.start("Settings mirroring");
            WorkbenchSettingsMirrorTest.run();
            report.passed();

            report.start("Pack export");
            WorkbenchPackTest.run();
            report.passed();

            report.start("Terrain controls");
            WorkbenchTerrainControlsTest.run();
            report.passed();

            report.start("World regeneration");
            WorldRegenerationTest.run();
            report.passed();

            report.start("Editing session");
            WorkbenchEditingSessionTest.run();
            report.passed();

            report.start("Editor controls");
            WorkbenchEditorsTest.run();
            report.passed();

            report.start("Colour editor");
            ColourEditorTest.run();
            LiveColourInputTest.run();
            report.passed();

            report.start("Tree preset library");
            TreePresetLibraryTest.run();
            report.passed();

            report.start("Recipe editor");
            RecipeEditorTest.run();
            report.passed();

            report.start("Regional scouting overlay");
            DecorationMapOverlayTest.run();
            report.passed();

            report.start("Inherited decoration editors");
            NativeDecorationEditorsTest.run();
            report.passed();

            report.complete();
        }
        catch (Exception | Error failure) {
            report.failed(failure);
            throw failure;
        }

        System.out.println("Workbench climate, pack and regeneration checks passed");
    }

    private static JsonObject override(String name, boolean complete) throws Exception {

        var method = WorkbenchDataPack.class.getDeclaredMethod("climateOverride", String.class, boolean.class);
        method.setAccessible(true);
        try {
            return (JsonObject) method.invoke(null, name, complete);
        }
        catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof Exception cause) {
                throw cause;
            }

            throw exception;
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
