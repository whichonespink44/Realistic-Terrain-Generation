package com.whichonespink.rtg.workbench;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;

import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.test.CheckReport;
import com.whichonespink.rtg.workbench.colour.LiveColourInputTest;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSessionTest;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditorsTest;
import com.whichonespink.rtg.workbench.editor.colour.ColourEditorTest;
import com.whichonespink.rtg.workbench.editor.decoration.NativeDecorationEditorsTest;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditorTest;
import com.whichonespink.rtg.workbench.map.RegionalMapOverlayTest;
import com.whichonespink.rtg.workbench.nursery.TreePresetLibraryTest;
import com.whichonespink.rtg.workbench.settings.WorkbenchSettingsMirrorTest;

/**
 * Runs the standalone Workbench checks and verifies biome climate overrides.
 * <p>
 * No client or test world is required.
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
            List.of("Biome climate fixtures", "Settings mirroring", "Pack export",
                "Terrain controls", "World regeneration", "Editing session", "Editor controls", "Colour editor",
                "Tree preset library", "Recipe editor", "Regional scouting overlay", "Inherited decoration editors"));
        try {
            report.start("Biome climate fixtures");
            check(BiomeClimateOverrides.TEMPERATE_UPLANDS.equals(List.of(
                    "windswept_hills", "windswept_gravelly_hills", "windswept_forest",
                    "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "stony_shore")),
                "Only temperate uplands receive the runtime adjustment");
            check(BiomeClimateOverrides.TEMPERATE_TEMPERATURE == .5, "Upland temperature");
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
            RegionalMapOverlayTest.run();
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

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
