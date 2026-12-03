package com.whichonespink.rtg.generation;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.carver.CanyonCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.CaveCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.protection.CarvingProtection;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Checks surface protection through the installed carving hooks.
 *
 * <p>Counting terrain samples exercise height boundaries and per-context column caching.
 * Native ellipsoid and randomized cave fixtures compare blocks, carving masks and random
 * consumption. Configuration changes are restored after the test.</p>
 */
public final class CarverSurfaceProtectionTest {

    @GameTest
    public void protectionAndCarving(GameTestHelper test) {

        run(test.getLevel());
        test.succeed();
    }

    private static void run(ServerLevel level) {

        var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        try {
            String saved = Files.readString(path);
            try {
                configure(true);
                var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
                    .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow();
                var source = new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings);
                var generator = new NoiseBasedChunkGenerator(source, settings);
                check(GenerationProtection.active(generator), "Fixture uses complete RTG terrain");
                var depth = new CountingDepth();
                RandomState random = RandomState.create(generator.generatorSettings().value(),
                    level.registryAccess().lookupOrThrow(Registries.NOISE), 1234);
                Field sampler = RandomState.class.getDeclaredField("sampler");
                sampler.setAccessible(true);
                var zero = DensityFunctions.constant(0);
                sampler.set(random, new Climate.Sampler(zero, zero, zero, zero, depth, zero, List.of()));
                boundaries(level, generator, random, depth);
                placement(level, generator, random, depth);
                riverBed(level, generator, random, depth, sampler);
            }
            finally {
                Files.writeString(path, saved);
                WorldgenConfig.load();
            }
        }
        catch (IOException | ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void boundaries(ServerLevel level, NoiseBasedChunkGenerator generator,
                                   RandomState random, CountingDepth depth) throws IOException {

        CarvingProtection first = protection(context(level, generator, random));
        check(first.rtg$protect(0, 63, 0) && first.rtg$protect(0, 320, 0), "Y63 and above protected");
        check(depth.calls == 0, "Height cutoff does not sample terrain");
        depth.surface = 80;
        check(!first.rtg$protect(0, 62, 0), "Exact roof boundary is allowed at Y62");
        check(depth.calls == 1, "First column sampled once");
        depth.surface = 0;
        check(!first.rtg$protect(0, 61, 0) && depth.calls == 1, "Column reused across heights");
        int calls = depth.calls;
        for (int[] column : new int[][]{{-1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-1, 1}}) {
            check(first.rtg$protect(column[0], 62, column[1]), "Low surface is protected");
        }

        check(depth.calls == calls + 5, "Signed column keys remain distinct");
        CarvingProtection second = protection(context(level, generator, random));
        check(second.rtg$protect(0, 62, 0) && depth.calls == calls + 6,
            "New context owns a fresh column cache");
        depth.surface = 80.5;
        check(!second.rtg$protect(2, 62, 2), "Fractional surface above boundary");
        depth.surface = 79.5;
        check(second.rtg$protect(3, 62, 3), "Fractional surface below boundary");
        depth.surface = 58;
        check(!second.rtg$protect(4, 40, 4) && second.rtg$protect(4, 41, 4),
            "Strict eighteen-block roof comparison");
        configure(false);
        calls = depth.calls;
        check(first.rtg$protect(0, 63, 0), "Existing context retains enabled setting");
        CarvingProtection disabled = protection(context(level, generator, random));
        check(!disabled.rtg$protect(0, 63, 0) && !disabled.rtg$protect(0, 40, 0),
            "New disabled context allows carving at all heights");
        check(depth.calls == calls, "Disabled protection does not sample terrain");
        depth.surface = 200;
        check(!disabled.rtg$protect(8, 190, 8, false), "Ordinary caves may open at the surface");
        check(disabled.rtg$protect(8, 190, 8, true), "Canyons retain the surface cover");
        check(!disabled.rtg$protect(8, 100, 8, true), "High underground canyons remain available");
        check(depth.calls == calls + 1, "Canyon guard shares one cached sample per column");
        calls = depth.calls;
        configure(true);
        check(!disabled.rtg$protect(0, 63, 0), "Existing disabled context remains disabled");
        var vanilla = new NoiseBasedChunkGenerator(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)),
            level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(
                NoiseGeneratorSettings.OVERWORLD));
        CarvingProtection inactive = protection(context(level, vanilla, random));
        check(!inactive.rtg$protect(0, 63, 0) && !inactive.rtg$protect(0, 40, 0)
            && depth.calls == calls, "Non-RTG generator bypasses protection without sampling");
    }

    private static void placement(ServerLevel level, NoiseBasedChunkGenerator generator,
                                  RandomState random, CountingDepth depth) throws IOException {

        depth.surface = 1000;
        var carver = new FixtureCarver();
        var config = (CaveCarverConfiguration) level.registryAccess().lookupOrThrow(Registries.CONFIGURED_CARVER)
            .getValue(Identifier.withDefaultNamespace("cave")).config();
        ChunkAccess chunk = level.getChunk(3, 3);
        configure(false);
        prepare(chunk);
        var unprotectedMask = new CarvingMask(level.getHeight(), level.getMinY());
        check(carver.ellipsoid(context(level, generator, random), config, chunk, level, unprotectedMask),
            "Native ellipsoid carves fixture");
        boolean[] nativeAir = air(chunk);
        configure(true);
        prepare(chunk);
        var protectedMask = new CarvingMask(level.getHeight(), level.getMinY());
        check(carver.ellipsoid(context(level, generator, random), config, chunk, level, protectedMask),
            "Protected ellipsoid still carves below cutoff");
        check(Arrays.equals(unprotectedMask.toArray(), protectedMask.toArray()),
            "Rejected blocks remain marked in the native carving mask");
        int index = 0;
        int rejected = 0;
        for (int x = 48; x < 64; x++) {
            for (int z = 48; z < 64; z++) {
                for (int y = 20; y <= 90; y++) {
                    boolean expected = nativeAir[index++] && y <= 62;
                    BlockState expectedState = Blocks.STONE.defaultBlockState();
                    if (expected) {
                        expectedState = Blocks.CAVE_AIR.defaultBlockState();
                    }

                    check(chunk.getBlockState(new BlockPos(x, y, z)).equals(expectedState),
                        "Protection changes only rejected native block writes");
                    if (nativeAir[index - 1] && y > 62) {
                        rejected++;
                    }
                }
            }
        }

        check(rejected > 0, "Fixture exercises rejected blocks");

        configure(false);
        var canyon = new FixtureCanyon();
        var canyonConfig = (CanyonCarverConfiguration) level.registryAccess()
            .lookupOrThrow(Registries.CONFIGURED_CARVER).getValue(Identifier.withDefaultNamespace("canyon")).config();
        depth.surface = 64;
        prepare(chunk);
        canyon.ellipsoid(context(level, generator, random), canyonConfig, chunk, level,
            new CarvingMask(level.getHeight(), level.getMinY()));
        check(chunk.getBlockState(new BlockPos(56, 63, 56)).is(Blocks.STONE),
            "The native canyon carveBlock dispatch protects the surface");
        depth.surface = 200;
        prepare(chunk);
        canyon.ellipsoid(context(level, generator, random), canyonConfig, chunk, level,
            new CarvingMask(level.getHeight(), level.getMinY()));
        check(chunk.getBlockState(new BlockPos(56, 63, 56)).isAir(),
            "The native canyon dispatch allows carving beneath high terrain");
        depth.surface = 1000;

        // Exercise the native randomized cave path, not just the ellipsoid helper.
        int marked = 0;
        for (long seed : new long[]{1, 23, 1234, 98765}) {
            configure(false);
            prepare(chunk);
            RandomSource off = RandomSource.create(seed);
            var offMask = new CarvingMask(level.getHeight(), level.getMinY());
            carver.carve(context(level, generator, random), config, chunk, level::getBiome,
                off, new AirAquifer(), chunk.getPos(), offMask);
            configure(true);
            prepare(chunk);
            RandomSource on = RandomSource.create(seed);
            var onMask = new CarvingMask(level.getHeight(), level.getMinY());
            carver.carve(context(level, generator, random), config, chunk, level::getBiome,
                on, new AirAquifer(), chunk.getPos(), onMask);
            long next = off.nextLong();
            check(next == on.nextLong(), "Native cave random consumption unchanged");
            for (long bits : offMask.toArray()) {
                marked += Long.bitCount(bits);
            }

            System.out.println("CARVER BASELINE " + seed + " mask=" + Arrays.hashCode(offMask.toArray())
                + " next=" + next);
            check(Arrays.equals(offMask.toArray(), onMask.toArray()), "Native cave mask unchanged");
        }

        check(marked > 0, "Randomized cave fixtures visit carving candidates");
    }

    private static void riverBed(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random,
                                 CountingDepth depth, Field sampler) throws ReflectiveOperationException, IOException {

        configure(false);
        depth.surface = 200;
        var zero = DensityFunctions.zero();
        var routing = new RiverRouting(zero, zero, zero, zero,
            DensityFunctions.constant(-1), DensityFunctions.constant(-1));
        sampler.set(random, new Climate.Sampler(zero, zero, zero, zero, depth, routing, List.of()));
        ChunkAccess chunk = level.getChunk(3, 3);
        prepare(chunk);
        var carver = new FixtureCarver();
        var config = (CaveCarverConfiguration) level.registryAccess().lookupOrThrow(Registries.CONFIGURED_CARVER)
            .getValue(Identifier.withDefaultNamespace("cave")).config();
        var mask = new CarvingMask(level.getHeight(), level.getMinY());
        carver.bedEllipsoid(context(level, generator, random), config, chunk, level, mask);
        check(chunk.getBlockState(new BlockPos(56, 55, 56)).is(Blocks.STONE),
            "Native carver preserves river support with surface cave protection disabled");
        check(chunk.getBlockState(new BlockPos(56, 56, 56)).isAir(), "Cave remains open above support");
        check(chunk.getBlockState(new BlockPos(56, 50, 56)).isAir(), "Cave remains open below support");
        sampler.set(random, new Climate.Sampler(zero, zero, zero, zero, depth, zero, List.of()));
        prepare(chunk);
        carver.bedEllipsoid(context(level, generator, random), config, chunk, level,
            new CarvingMask(level.getHeight(), level.getMinY()));
        check(chunk.getBlockState(new BlockPos(56, 55, 56)).isAir(), "Absent river routing leaves carving unchanged");
    }

    private static CarvingContext context(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random) {

        GenerationPolicyFixture.capture(generator);
        return new CarvingContext(generator, level.registryAccess(), level, null, random,
            generator.generatorSettings().value().surfaceRule());
    }

    private static CarvingProtection protection(CarvingContext context) {

        return (CarvingProtection) context;
    }

    private static void configure(boolean enabled) throws IOException {

        Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5"),
            "{features:{protect_surface_from_carvers:" + enabled + "}}");
        WorldgenConfig.load();
    }

    private static void prepare(ChunkAccess chunk) {

        for (int x = 48; x < 64; x++) {
            for (int z = 48; z < 64; z++) {
                for (int y = 20; y <= 90; y++) {
                    chunk.setBlockState(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
                }
            }
        }
    }

    private static boolean[] air(ChunkAccess chunk) {

        boolean[] result = new boolean[16 * 16 * 71];
        int index = 0;
        for (int x = 48; x < 64; x++) {
            for (int z = 48; z < 64; z++) {
                for (int y = 20; y <= 90; y++) {
                    result[index++] = chunk.getBlockState(new BlockPos(x, y, z)).isAir();
                }
            }
        }

        return result;
    }

    private static final class FixtureCarver extends CaveWorldCarver {

        private FixtureCarver() {

            super(CaveCarverConfiguration.CODEC);
        }

        private boolean ellipsoid(CarvingContext context, CaveCarverConfiguration config, ChunkAccess chunk,
                                  ServerLevel level, CarvingMask mask) {

            return carveEllipsoid(context, config, chunk, level::getBiome, new AirAquifer(),
                56, 63, 56, 4, 4, mask, FixtureCarver::skip);
        }

        private boolean bedEllipsoid(CarvingContext context, CaveCarverConfiguration config, ChunkAccess chunk,
                                     ServerLevel level, CarvingMask mask) {

            return carveEllipsoid(context, config, chunk, level::getBiome, new AirAquifer(),
                56, 55, 56, 4, 8, mask, FixtureCarver::skip);
        }

        private static boolean skip(CarvingContext context, double x, double y, double z, int blockY) {

            return x * x + y * y + z * z >= 1;
        }
    }

    private static final class FixtureCanyon extends CanyonWorldCarver {

        private FixtureCanyon() {

            super(CanyonCarverConfiguration.CODEC);
        }

        private boolean ellipsoid(CarvingContext context, CanyonCarverConfiguration config, ChunkAccess chunk,
                                  ServerLevel level, CarvingMask mask) {

            return carveEllipsoid(context, config, chunk, level::getBiome, new AirAquifer(),
                56, 63, 56, 4, 4, mask, FixtureCarver::skip);
        }
    }

    private static final class AirAquifer implements Aquifer {

        @Override
        public BlockState computeSubstance(
            DensityFunction.FunctionContext context, double density) {

            return Blocks.CAVE_AIR.defaultBlockState();
        }

        @Override
        public boolean shouldScheduleFluidUpdate() {

            return false;
        }
    }

    private static final class CountingDepth implements DensityFunction.SimpleFunction {

        private double surface;
        private int calls;

        @Override
        public double compute(FunctionContext context) {

            check(context.blockY() == 128, "Terrain sampling uses fixed Y128");
            calls++;
            return (surface - 128) / 128;
        }

        @Override
        public double minValue() {

            return -100;
        }

        @Override
        public double maxValue() {

            return 100;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            return DensityFunctions.constant(0).codec();
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
