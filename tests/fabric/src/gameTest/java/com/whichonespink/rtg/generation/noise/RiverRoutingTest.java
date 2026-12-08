package com.whichonespink.rtg.generation.noise;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainCompilation;

public final class RiverRoutingTest {

    @GameTest
    public void wrappedRouting(GameTestHelper test) {

        DensityFunction zero = DensityFunctions.constant(0);
        RiverRouting routing = new RiverRouting(zero, zero, zero, zero, zero, zero).seeded(42);
        DensityFunction wrapped = DensityFunctions.cacheOnce(DensityFunctions.cache2d(routing));
        test.assertTrue(RiverRouting.find(wrapped) == routing, "Nested markers retain the seeded router");
        test.assertTrue(RiverRouting.requireSeeded(wrapped, "Missing router") == routing,
            "Seeded lookup accepts wrapped routing");
        test.assertTrue(RiverRouting.find(zero) == null && RiverRouting.find(null) == null,
            "Unrelated functions have no router");
        boolean rejected = false;
        try {
            RiverRouting.requireSeeded(new RiverRouting(zero, zero, zero, zero, zero, zero), "Unseeded router");
        }
        catch (IllegalStateException exception) {
            rejected = true;
        }

        test.assertTrue(rejected, "Unseeded woodland fields are rejected");
        test.succeed();
    }

    @GameTest
    public void seededSamplerAndStructurePreparation(GameTestHelper test) throws Exception {

        var compilation = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        var state = RandomState.create(compilation.settings(), compilation.noises(), 4229393607241102979L);
        test.assertTrue(RiverRouting.requireSeeded(state.sampler().weirdness(), "Missing seeded router") != null,
            "Runtime sampler retains its routing fields");
        DensityFunction source = state.router().finalDensity();
        DensityFunction original = RiverRouting.compiledOriginal(source);
        if (Boolean.getBoolean("rtg.testCompiledRouting")) {
            test.assertTrue(original != null, "C2ME compilation was exercised");
        }

        if (original != null) {
            verifyPreparation(test, source, original);
            try (var scope = StructureHeightCache.open()) {
                verifyPreparation(test, source, original);
            }
        }

        test.succeed();
    }

    private static void verifyPreparation(GameTestHelper test, DensityFunction source, DensityFunction original) {

        RecordingVisitor visitor = new RecordingVisitor();
        try (var mapper = new DensityGraphMapper(visitor, false, true)) {
            DensityFunction prepared = mapper.apply(source);
            test.assertTrue(prepared == mapper.apply(original), "Compiled and original roots share preparation");
            test.assertTrue(prepared == mapper.apply(source), "Repeated compiled roots reuse preparation");
            test.assertTrue(!visitor.visited.contains(source), "Structure preparation visits the fallback graph");
            for (int x : new int[]{-33, 0, 31, 2048}) {
                var point = new DensityFunction.SinglePointContext(x, 80, 33);
                test.assertTrue(Double.doubleToLongBits(prepared.compute(point))
                    == Double.doubleToLongBits(original.compute(point)), "Fallback values remain exact");
            }
        }
    }

    private static final class RecordingVisitor implements DensityFunction.Visitor {

        private final List<DensityFunction> visited = new ArrayList<>();

        @Override
        public DensityFunction apply(DensityFunction function) {

            visited.add(function);
            return function;
        }
    }
}
