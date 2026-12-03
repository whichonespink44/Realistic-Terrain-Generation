package com.whichonespink.rtg;

import java.util.LinkedHashMap;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.MountainCaves;
import com.whichonespink.rtg.terrain.TerrainCompilation;
import com.whichonespink.rtg.terrain.TerrainResources;
import com.whichonespink.rtg.terrain.TerrainSettingsBuilder;
import com.whichonespink.rtg.terrain.noise.ProtectedCaveDensity;

/**
 * Checks the mountain cave interior guard and its density-function representation.
 *
 * <p>Controlled inputs cover height and terrain-strength cutoffs, roof protection and enclosed native cavities.
 * Codec and resource checks guard the cave functions included in the assembled terrain graph.
 */
public final class MountainCavesGameTest {

    @GameTest
    public void interiorGuard(GameTestHelper test) throws Exception {

        var unused = new UnreachableDensity();
        var high = new DensityFunction.SinglePointContext(0, 120, 0);
        var low = new DensityFunction.SinglePointContext(0, 63, 0);
        var solid = DensityFunctions.constant(4);
        var deep = DensityFunctions.constant(1);
        test.assertTrue(new ProtectedCaveDensity(solid, unused, unused).compute(low) == 4,
            "The lower boundary must not sample cover or chamber noise");
        test.assertTrue(new ProtectedCaveDensity(DensityFunctions.constant(0.5), unused, unused).compute(high) == 0.5,
            "Thin terrain must not sample cover or chamber noise");
        test.assertTrue(new ProtectedCaveDensity(solid, DensityFunctions.constant(0.25), unused).compute(high) == 4,
            "The surface cover must not sample chamber noise");
        var interior = new ProtectedCaveDensity(solid, deep, DensityFunctions.constant(-1));
        test.assertTrue(interior.compute(high) < 0, "Covered interiors must admit native cavities");
        var denseInterior = new ProtectedCaveDensity(DensityFunctions.constant(64),
            DensityFunctions.constant(0.375), DensityFunctions.constant(-0.5));
        test.assertTrue(denseInterior.compute(new DensityFunction.SinglePointContext(0, 79, 0)) == -0.5,
            "Full cover must preserve the native cavity even inside very dense terrain");
        var transition = new ProtectedCaveDensity(solid, DensityFunctions.constant(0.3125),
            DensityFunctions.constant(-0.5));
        test.assertTrue(transition.compute(high) > 0, "The transition must retain a protective solid margin");
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var encoded = DensityFunction.CODEC.encodeStart(ops, interior).getOrThrow();
        var decoded = DensityFunction.CODEC.parse(ops, encoded).getOrThrow();
        test.assertTrue(decoded.compute(high) == interior.compute(high), "Saved density must retain the cave guard");

        var functions = new LinkedHashMap<String, JsonElement>();
        var nativeDensity = TerrainResources.read("base/router").getAsJsonObject("final_density").get("argument1");
        MountainCaves.install(functions, nativeDensity);
        String upper = functions.get("complete/caves/protected").toString();
        test.assertTrue(upper.contains("minecraft:cave_cheese") && upper.contains("minecraft:cave_layer")
            && upper.contains("pillars"), "Upper caverns must retain native chamber and pillar shapes");
        String spaghetti = functions.get("complete/caves/spaghetti").toString();
        test.assertTrue(upper.contains("rtg:terrain/complete/caves/spaghetti")
            && spaghetti.contains("minecraft:spaghetti_3d_1") && spaghetti.contains("minecraft:spaghetti_3d_2")
            && spaghetti.contains("spaghetti_roughness_function"), "Native 3D tunnels must join the guarded chambers");
        test.assertTrue(!upper.contains("/caves/entrances") && !upper.contains("/caves/spaghetti_2d")
                && !upper.contains("/caves/noodle") && !spaghetti.contains("minecraft:cave_entrance"),
            "Entrance noise, low-elevation 2D tunnels and noodles must remain excluded from the upper graph");
        entrancePolicies(test);
        test.succeed();
    }

    private static void entrancePolicies(GameTestHelper test) throws Exception {

        var tuning = GenerationSettings.completePreset();
        var protectedSettings = TerrainSettingsBuilder.build(tuning, true);
        var openSettings = TerrainSettingsBuilder.build(tuning, false);
        test.assertTrue(protectedSettings.equals(TerrainSettingsBuilder.build(tuning)),
            "Existing callers retain the Director's Cut graph");
        var protectedRouter = protectedSettings.getAsJsonObject("noise_router");
        var openRouter = openSettings.getAsJsonObject("noise_router");
        var protectedDensity = protectedRouter.getAsJsonObject("final_density");
        var openDensity = openRouter.getAsJsonObject("final_density");
        test.assertTrue(protectedDensity.get("when_out_of_range").equals(openDensity.get("when_out_of_range")),
            "Entrance policy preserves the entire lower cave and river graph");
        test.assertTrue(openDensity.get("when_in_range").toString().contains("/caves/entrances")
                && !openDensity.get("when_in_range").toString().contains("/caves/protected"),
            "Open upper caves retain native entrance terms without the surface guard");
        test.assertTrue(openDensity.get("when_in_range").toString().contains("complete/river_passage"),
            "Open caves retain underground river composition");
        protectedRouter.remove("final_density");
        openRouter.remove("final_density");
        test.assertTrue(protectedSettings.equals(openSettings), "All other terrain and climate settings are unchanged");
        var protectedCompilation = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning, true);
        var openCompilation = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning, false);
        var protectedState = RandomState.create(protectedCompilation.settings(), protectedCompilation.noises(),
            4229393607241102979L);
        var openState = RandomState.create(openCompilation.settings(), openCompilation.noises(), 4229393607241102979L);
        int openings = 0;
        long started = System.nanoTime();
        for (int x = -1024; x <= 1024; x += 128) {
            for (int z = -1024; z <= 1024; z += 128) {
                var lower = new DensityFunction.SinglePointContext(x, 40, z);
                test.assertTrue(protectedState.router().finalDensity().compute(lower)
                    == openState.router().finalDensity().compute(lower), "Lower density remains identical");
                for (int y = 64; y <= 192; y += 16) {
                    var point = new DensityFunction.SinglePointContext(x, y, z);
                    double before = protectedState.router().finalDensity().compute(point);
                    double after = openState.router().finalDensity().compute(point);
                    if (before > 0 && after < 0) {
                        openings++;
                    }
                }
            }
        }

        test.assertTrue(openings > 0, "Unprotected graph admits additional upper cave space");
        System.out.println("CAVE ENTRANCE POLICY addedAirSamples=" + openings
            + " samplingMs=" + (System.nanoTime() - started) / 1_000_000);
    }

    private static final class UnreachableDensity implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            throw new AssertionError("Ineligible terrain evaluated a guarded density");
        }

        @Override
        public double minValue() {

            return -1;
        }

        @Override
        public double maxValue() {

            return 1;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test sentinel is not serializable");
        }
    }
}
