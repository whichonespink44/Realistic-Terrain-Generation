package com.whichonespink.rtg.surface.rock;

import java.io.IOException;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainCompilation;

public final class WindsweptCoverTest {

    @GameTest
    public void coherentCoverKeepsExposedFacesAndAuthoredControls(GameTestHelper test) {

        var settings = RockSurfaceSettings.defaults().with(14, 5).with(31, .3).with(32, 47).with(33, .82);
        for (double weather : new double[]{-1, -.5, 0, .5, 1}) {
            test.assertTrue(material(settings, 2, 2, weather) == 8, "Gentle interiors retain continuous turf");
            test.assertTrue(material(settings, 30, 30, weather) == 9,
                "Exposed slopes retain the second cover material");
            test.assertTrue(material(settings, 60, 0, weather) == -1,
                "Gentle surroundings cannot paint over a steep local face");
            boolean leftTurf = false;
            for (int step = 0; step <= 470; step++) {
                int material = material(settings, step / 10.0, 12, weather);
                if (material != 8) {
                    leftTurf = true;
                }

                test.assertTrue(!leftTurf || material != 8,
                    "A steadily steepening hillside does not acquire a second turf ring");
            }
        }

        test.assertTrue(material(settings, 12, 12, 0) == 8,
            "A narrow near-miss joins the turf edge");
        test.assertTrue(material(settings, 16, 12, 0) == 9,
            "Edge bleed does not spread across clearly exposed ground");
        test.assertTrue(material(settings.with(31, 1), 30, 30, 0) == 8,
            "Cover bias still allows more turf without changing the palette");
        test.assertTrue(material(settings.with(32, 20), 30, 30, 0) == -1,
            "The authored maximum slope still limits cover");
        test.succeed();
    }

    @GameTest
    public void grassFoundationAndRockOutcrops(GameTestHelper test) {

        var settings = RockSurfaceSettings.defaults().with(14, 5).with(31, .3).with(32, 47).with(33, .82);
        for (double weather : new double[]{-1, -.5, 0, .5, 1}) {
            for (double edge : new double[]{-1, 0, 1}) {
                test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings, 4, 0, 0, edge, weather) == -1,
                    "Steep local faces keep the existing rock treatment");
                test.assertTrue(RockSurfaceRule.windsweptGravellyHillsMaterial(settings, 4, 0, 0, edge, weather) == -1,
                    "Gravelly Hills preserves the same steep-face cutoff");
            }
        }

        test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings, 0, 0, 0, 0, -1) == 8,
            "Flat ground keeps its grass foundation outside rock patches");
        test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings, 0, 0, 0, 0, 1) == 9,
            "Rock patches can extend onto flat ground");
        double slope = Math.tan(Math.toRadians(35));
        test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings, slope, slope, 0, 0, -1) == 8,
            "Intermediate slopes can retain grass");
        test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings, slope, slope, 0, 0, 1) == 9,
            "The same slope can carry an independently selected rock patch");
        test.assertTrue(RockSurfaceRule.windsweptHillsMaterial(settings.with(32, 20), slope, slope, 0, 0, -1) == -1,
            "Authored steep-face limits remain effective");
        test.succeed();
    }

    @GameTest
    public void seededMixReachesGentleGround(GameTestHelper test) throws IOException {

        var settings = RockSurfaceSettings.defaults().with(14, 5).with(31, .3).with(32, 47).with(33, .82);
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        for (long seed : new long[]{4229393607241102979L, 1234567L, -7654321L}) {
            var noise = RandomState.create(compiled.settings(), compiled.noises(), seed).getOrCreateNoise(
                Noises.SURFACE);
            for (int angle : new int[]{0, 15, 25, 35}) {
                double slope = Math.tan(Math.toRadians(angle));
                int stone = 0;
                int gravel = 0;
                int changes = 0;
                int previous = -1;
                for (int z = 700; z < 1212; z++) {
                    for (int x = 2100; x < 2612; x++) {
                        double edge = noise.getValue(x / settings.coverPatchScale(), 719,
                            z / settings.coverPatchScale());
                        double weather = noise.getValue(x * 1.7, 47, z * 1.7);
                        int slot = RockSurfaceRule.windsweptHillsMaterial(settings, slope, slope, 0, edge, weather);
                        int gravelSlot = RockSurfaceRule.windsweptGravellyHillsMaterial(settings, slope, slope, 0,
                            edge, weather);
                        test.assertTrue(slot != 9 || gravelSlot == 9,
                            "Gravelly coverage extends the same coherent patches");
                        if (gravelSlot == 9) {
                            gravel++;
                        }

                        if (slot == 9) {
                            stone++;
                        }

                        if (x > 2100 && previous != slot) {
                            changes++;
                        }

                        previous = slot;
                    }
                }

                double coverage = stone / 262144.0;
                double extraGravel = (gravel - stone) / 262144.0;
                test.assertTrue(extraGravel > .02 && extraGravel < .12,
                    "Gravelly Hills has a modest reduction in grass with the same fields");
                System.out.println("WINDSWEPT MIX seed=" + seed + " angle=" + angle + " stone=" + coverage
                    + " extraGravel=" + extraGravel + " adjacentChanges=" + changes);
                test.assertTrue(coverage > .02 && coverage < .5,
                    "Real seeded noise produces visible outcrops while retaining a grass majority");
                test.assertTrue(changes < 262144 / 8,
                    "The mix forms patches rather than alternating blocks");
            }
        }

        test.succeed();
    }

    @GameTest
    public void forestPreservesWoodlandFloorBelowSteepBanks(GameTestHelper test) {

        var settings = RockSurfaceSettings.defaults().with(14, 6).with(32, 47).with(33, .82);
        for (double angle : new double[]{0, 10, 20, 30, 35}) {
            double slope = Math.tan(Math.toRadians(angle));
            for (double shelter : new double[]{-24, 0, 24}) {
                for (double edge : new double[]{-1, 0, 1}) {
                    for (double weather : new double[]{-1, 0, 1}) {
                        int previous = RockSurfaceRule.slopeCoverMaterial(settings, slope, .5, shelter, edge, weather);
                        int actual = RockSurfaceRule.windsweptForestMaterial(settings, slope, .5, shelter, edge,
                            weather);
                        test.assertTrue(actual == previous,
                            "Gentler forest slopes retain the exact grass and rooted-dirt selection");
                    }
                }
            }
        }

        double bank = Math.tan(Math.toRadians(40));
        test.assertTrue(RockSurfaceRule.slopeCoverMaterial(settings, bank, .5, 0, 0, 0) >= 8,
            "The reference bank previously retained woodland cover");
        test.assertTrue(RockSurfaceRule.windsweptForestMaterial(settings, bank, .5, 0, 0, 0) == -1,
            "A steep bank now delegates to the existing rocky treatment");
        for (double edge : new double[]{-1, 0, 1}) {
            test.assertTrue(RockSurfaceRule.windsweptForestMaterial(settings, 2, .5, 0, edge, 0) == -1,
                "Strongly exposed faces always retain rock");
        }

        test.assertTrue(RockSurfaceRule.windsweptForestMaterial(settings.with(32, 65), bank, .5, 0, 0, 0) >= 8,
            "The transition follows the authored maximum cover slope");
        test.succeed();
    }

    private static int material(RockSurfaceSettings settings, double localAngle, double broadAngle, double weather) {

        return RockSurfaceRule.slopeCoverMaterial(settings, Math.tan(Math.toRadians(localAngle)),
            Math.tan(Math.toRadians(broadAngle)), 0, 0, weather);
    }
}
