package com.whichonespink.rtg.generation;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Checks forced surface water and delegation to the native aquifer.
 *
 * <p>Controlled floors, density values and water kinds exercise vertical boundaries and fluid-update
 * flags. Counting probes compare cached and uncached paths, coordinate collisions and fresh
 * NoiseChunk ownership. The diagnostic switch is restored after both modes are checked.</p>
 */
public final class SurfaceWaterAquiferTest {

    @GameTest
    public void surfaceWaterContract(GameTestHelper test) throws Exception {

        String key = "rtg.disableRiverColumnCache";
        String previous = System.getProperty(key);
        try {
            for (boolean cached : new boolean[]{false, true}) {
                System.setProperty(key, Boolean.toString(!cached));
                for (int kind = 0; kind < 4; kind++) {
                    for (double floor : new double[]{49, 58.5, 62, 63, 64}) {
                        var depth = new Depth(floor);
                        Aquifer aquifer = fixture(test, kind, depth);
                        var nativeAquifer = new NativeAquifer();
                        replaceDelegate(aquifer, nativeAquifer);
                        for (int y = 49; y <= 64; y++) {
                            for (double density : new double[]{-1, 0, 1, Double.NaN}) {
                                boolean forced = density <= 0 && y >= 51 && y < 63 && floor < 63
                                    && ((kind == 1 || kind == 2) && y >= Math.floor(floor) - 2
                                    || kind == 3 && y >= 59 && y >= Math.floor(floor) - 1);
                                int calls = nativeAquifer.calls;
                                var result = aquifer.computeSubstance(new DensityFunction.SinglePointContext(1, y, -2), density);
                                check(result.is(forced ? Blocks.WATER : Blocks.DIAMOND_BLOCK), "Surface water boundary preserved");
                                check(nativeAquifer.calls == calls + (forced ? 0 : 1), "Native delegate called only for fallback");
                                check(aquifer.shouldScheduleFluidUpdate() == !forced, "Forced water suppresses fluid updates");
                            }
                        }
                    }
                }

                var depth = new Depth(58);
                var aquifer = fixture(test, 1, depth);
                depth.calls = 0;
                check(field(aquifer, "kinds") == null, "Column cache starts unallocated");
                for (int x : new int[]{0, 1, 0, 16, 0}) {
                    aquifer.computeSubstance(new DensityFunction.SinglePointContext(x, 60, 0), -1);
                }

                check(depth.calls == (cached ? 4 : 5), "Full coordinate keys preserve cache collisions and disabled path");
                int calls = depth.calls;
                aquifer.computeSubstance(new DensityFunction.SinglePointContext(0, 61, 0), -1);
                check(depth.calls == calls, "Last column shortcut remains active in both modes");
                check((field(aquifer, "kinds") != null) == cached, "Diagnostic switch controls only column array allocation");
                fixture(test, 1, depth).computeSubstance(new DensityFunction.SinglePointContext(0, 60, 0), -1);
                check(depth.calls > calls, "New NoiseChunk owns a fresh cache");
            }
        }
        finally {
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }

        test.succeed();
    }

    @GameTest
    public void coveredPassageWater(GameTestHelper test) throws Exception {

        var aquifer = fixture(test, 4, new Depth(180));
        var delegate = new NativeAquifer();
        replaceDelegate(aquifer, delegate);
        for (int y = 49; y <= 97; y++) {
            var context = new DensityFunction.SinglePointContext(-16, y, 16);
            var state = aquifer.computeSubstance(context, -1);
            boolean inside = y > 55 && y < 81;
            var expected = Blocks.DIAMOND_BLOCK;
            if (inside) {
                expected = y < 63 ? Blocks.WATER : Blocks.AIR;
            }

            test.assertTrue(state.is(expected),
                "Covered passage fills only its bounded water and air volume");
            test.assertTrue(aquifer.shouldScheduleFluidUpdate() == !inside, "Passage replacement owns its fluid flag");
            test.assertTrue(aquifer.computeSubstance(context, 1).is(Blocks.DIAMOND_BLOCK),
                "Positive density always delegates");
        }

        test.succeed();
    }

    @GameTest
    public void passageWaterEdge(GameTestHelper test) throws Exception {

        String previous = System.getProperty("rtg.disableRiverColumnCache");
        try {
            for (boolean cached : new boolean[]{false, true}) {
                System.setProperty("rtg.disableRiverColumnCache", Boolean.toString(!cached));
                var aquifer = fixture(test, 5, new Depth(180));
                replaceDelegate(aquifer, new NativeAquifer());
                for (int x : new int[]{-16, 16, -16, -32, 0, -32}) {
                    for (int y = 49; y <= 64; y++) {
                        var context = new DensityFunction.SinglePointContext(x, y, 16);
                        boolean water = x < 0 && y > 55 && y < 63;
                        boolean bed = x < 0 && y >= 51 && y <= 55;
                        var expected = Blocks.DIAMOND_BLOCK;
                        if (water) {
                            expected = Blocks.WATER;
                        }
                        else if (bed) {
                            expected = Blocks.STONE;
                        }

                        test.assertTrue(aquifer.computeSubstance(context, -1).is(expected),
                            "Covered water retains its volume and gains a bounded bed");
                        test.assertTrue(aquifer.shouldScheduleFluidUpdate() == !(water || bed),
                            "Forced water and solid support do not schedule fluid updates");
                        test.assertTrue(aquifer.computeSubstance(context, 1).is(Blocks.DIAMOND_BLOCK),
                            "Water collar never replaces solid terrain");
                    }
                }

                var open = fixture(test, 5, new Depth(64));
                replaceDelegate(open, new NativeAquifer());
                test.assertTrue(open.computeSubstance(new DensityFunction.SinglePointContext(-16, 55, 16), -1)
                    .is(Blocks.DIAMOND_BLOCK), "Open river columns do not acquire support");
            }
        }
        finally {
            if (previous == null) {
                System.clearProperty("rtg.disableRiverColumnCache");
            }
            else {
                System.setProperty("rtg.disableRiverColumnCache", previous);
            }
        }

        test.succeed();
    }

    private static final class WaterFootprint implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            return context.blockX() < 0 ? -1 : 1;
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

            throw new UnsupportedOperationException("Test water footprint");
        }
    }

    private static Aquifer fixture(GameTestHelper test, int kind, Depth depth) throws Exception {

        var level = test.getLevel();
        var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
            .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow().value();
        var random = RandomState.create(settings, level.registryAccess().lookupOrThrow(Registries.NOISE), 1234);
        var zero = DensityFunctions.zero();
        var routing = new RiverRouting(zero, DensityFunctions.constant(kind == 1 ? 0 : 1),
            DensityFunctions.constant(kind == 2 ? 1 : 0), DensityFunctions.constant(kind == 3 ? 1 : 0),
            DensityFunctions.constant(kind == 4 ? -1 : 1), kind == 5 ? new WaterFootprint() : DensityFunctions.constant(1));
        var sampler = new Climate.Sampler(zero, zero, DensityFunctions.constant(.5), zero, depth, routing, List.of());
        Field seed = Climate.Sampler.class.getDeclaredField("seed");
        seed.setAccessible(true);
        seed.set(sampler, 1234L);
        Field samplerField = RandomState.class.getDeclaredField("sampler");
        samplerField.setAccessible(true);
        samplerField.set(random, sampler);
        var marker = (DensityFunctions.BeardifierOrMarker) Class.forName(
            "net.minecraft.world.level.levelgen.DensityFunctions$BeardifierMarker").getEnumConstants()[0];
        var chunk = new NoiseChunk(1, random, 0, 0, settings.noiseSettings(),
            marker, settings, new Fluids(), Blender.empty());
        return (Aquifer) field(chunk, "aquifer");
    }

    private static void replaceDelegate(Aquifer aquifer, Aquifer replacement) throws Exception {

        for (Field field : aquifer.getClass().getDeclaredFields()) {
            if (field.getType() == Aquifer.class) {
                field.setAccessible(true);
                field.set(aquifer, replacement);
                return;
            }
        }

        throw new AssertionError("Surface aquifer wrapper was not installed");
    }

    private static Object field(Object target, String name) throws Exception {

        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Fluids implements Aquifer.FluidPicker {

        @Override
        public Aquifer.FluidStatus computeFluid(int x, int y, int z) {

            return new Aquifer.FluidStatus(63, Blocks.WATER.defaultBlockState());
        }
    }

    private static final class NativeAquifer implements Aquifer {

        private int calls;

        @Override
        public BlockState computeSubstance(DensityFunction.FunctionContext context, double density) {

            calls++;
            return Blocks.DIAMOND_BLOCK.defaultBlockState();
        }

        @Override
        public boolean shouldScheduleFluidUpdate() {

            return true;
        }
    }

    private static final class Depth implements DensityFunction.SimpleFunction {

        private final double height;
        private int calls;

        private Depth(double height) {

            this.height = height;
        }

        @Override
        public double compute(FunctionContext context) {

            calls++;
            return (height - 128) / 128;
        }

        @Override
        public double minValue() {

            return -2;
        }

        @Override
        public double maxValue() {

            return 2;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test depth");
        }
    }
}
