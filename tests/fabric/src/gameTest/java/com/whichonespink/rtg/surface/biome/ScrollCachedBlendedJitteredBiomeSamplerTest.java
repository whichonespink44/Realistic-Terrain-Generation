package com.whichonespink.rtg.surface.biome;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeManager.NoiseBiomeSource;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.noise.OpenSimplex2S;

public class ScrollCachedBlendedJitteredBiomeSamplerTest {

    private static final int TEST_WIDTH = 16, TEST_HEIGHT = 128;
    private static final double TEST_SURFACE_NOISE_FREQUENCY_XZ = 1.0 / 32.0;
    private static final double TEST_SURFACE_NOISE_FREQUENCY_Y = 1.0 / 64.0;
    private static final int TEST_DEEP_SURFACE_DEPTH = 12;
    private static final long TEST_ZOOM_SEED = 54321;

    private static final Holder<Biome> BIOME_A = biome(0.1f, 0.3f, 0x123456);
    private static final Holder<Biome> BIOME_B = biome(0.1f, 0.2f, 0x654321);
    private static final Holder<Biome> BIOME_C = biome(0.5f, 0.4f, 0xABCDEF);

    private static Holder<Biome> biome(float temperature, float downfall, int colour) {

        var biome = new Biome.BiomeBuilder().temperature(temperature).downfall(downfall)
            .specialEffects(new BiomeSpecialEffects.Builder().waterColor(colour).build())
            .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        return new Holder.Direct<>(biome, DataComponentMap.EMPTY);
    }

    @GameTest
    public void cacheConsistency(GameTestHelper test) {

        NoiseBiomeSource samples = ScrollCachedBlendedJitteredBiomeSamplerTest::getNoiseBiome;
        var single = new ScrollCachedBlendedJitteredBiomeSampler();
        ScrollCachedBlendedJitteredBiomeSampler.Multi multi = new ScrollCachedBlendedJitteredBiomeSampler.Multi();

        for (int z = 0; z < TEST_WIDTH; z++) {
            for (int x = 0; x < TEST_WIDTH; x++) {
                boolean airAbove = true;
                int surfaceDepthRemaining = 0;
                for (int y = TEST_HEIGHT; y >= 0; y--) {

                    double density = OpenSimplex2S.noise3_ImproveXZ(1234, x * TEST_SURFACE_NOISE_FREQUENCY_XZ,
                        y * TEST_SURFACE_NOISE_FREQUENCY_Y, z * TEST_SURFACE_NOISE_FREQUENCY_XZ);
                    if (density > 0) {

                        if (airAbove || surfaceDepthRemaining > 0) {
                            ScrollCachedBlendedJitteredBiomeSampler oneOff
                                = new ScrollCachedBlendedJitteredBiomeSampler();

                            var oneOffResult = oneOff.sample(x, y, z, TEST_ZOOM_SEED, samples);
                            var singleResult = single.sample(x, y, z, TEST_ZOOM_SEED, samples);
                            var multiResult = multi.sample(x, y, z, TEST_ZOOM_SEED, samples);

                            if (singleResult != oneOffResult) {
                                test.fail(String.format("Single-cached biome != one-off evaluation at %d,%d,%d", x,
                                    y, z));
                            }

                            if (multiResult != singleResult) {
                                test.fail(String.format("Multi-cached biome != single-cached biome at %d,%d,%d", x,
                                    y, z));
                            }

                            if (oneOffResult == BIOME_B) {
                                surfaceDepthRemaining = TEST_DEEP_SURFACE_DEPTH;
                            }
                        }

                        if (surfaceDepthRemaining > 0) {
                            surfaceDepthRemaining--;
                        }

                        airAbove = false;
                    }
                    else {
                        surfaceDepthRemaining = 0;
                        airAbove = true;
                    }

                }
            }
        }

        test.succeed();
    }

    private record Palette(List<? extends Holder<Biome>> entries) implements NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            if (x < -2 || (x == 0 && z == 0 && y == 0)) {
                return BIOME_A;
            }

            if (x > 2 || (x == 0 && z == 0 && y == 1)) {
                return BIOME_B;
            }

            return entries.get(Math.floorMod(x + 2 + 5 * (z + 2) + 25 * (y + 2), 61));
        }
    }

    @GameTest
    public void cacheContextAndTies(GameTestHelper test) {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var palette = new Palette(registry.listElements().toList());
        var multi = new ScrollCachedBlendedJitteredBiomeSampler.Multi();
        var single = new ScrollCachedBlendedJitteredBiomeSampler();
        NoiseBiomeSource other = ScrollCachedBlendedJitteredBiomeSamplerTest::getNoiseBiome;
        for (int y = 2; y <= 194; y += 64) {
            multi.sample(2, y, 2, TEST_ZOOM_SEED, other);
            single.sample(2, y, 2, TEST_ZOOM_SEED, other);
        }

        for (int y = 194; y >= 2; y -= 64) {
            for (long seed : new long[]{TEST_ZOOM_SEED, 3564542L, -17L}) {
                var fresh = new ScrollCachedBlendedJitteredBiomeSampler();
                var expected = fresh.sample(2, y, 2, seed, palette);
                test.assertTrue(multi.sample(2, y, 2, seed, palette) == expected, "Multi context switch");
                test.assertTrue(single.sample(2, y, 2, seed, palette) == expected, "Single context switch");
            }
        }

        for (int start : new int[]{-14, 18}) {
            var cache = new ScrollCachedBlendedJitteredBiomeSampler.Multi();
            cache.sample(start, 2, 2, 3564542L, palette);
            test.assertTrue(cache.sample(2, 2, 2, 3564542L, palette) == BIOME_A,
                "Equal weights use spatial order from " + start);
        }

        test.succeed();
    }

    @GameTest
    public void columnSites(GameTestHelper test) {

        var reference = new Vector3f();
        var sample = new Vector3f();
        BiomeJitterHelper.getJitter(TEST_ZOOM_SEED, -7, 0, 11, reference);
        boolean verticalChanged = false;
        for (int y = -16; y < 80; y++) {
            BiomeJitterHelper.getJitter(TEST_ZOOM_SEED, -7, y, 11, sample);
            test.assertTrue(sample.x == reference.x && sample.z == reference.z, "Column changed at " + y);
            verticalChanged |= sample.y != reference.y;
        }

        test.assertTrue(verticalChanged, "Vertical jitter should vary");
        test.succeed();
    }

    private record Uniform(Holder<Biome> biome) implements NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return biome;
        }
    }

    @GameTest
    public void uniformSourceChange(GameTestHelper test) {

        var cache = new ScrollCachedBlendedJitteredBiomeSampler.Multi();
        var first = new Uniform(BIOME_A);
        var second = new Uniform(BIOME_B);
        test.assertTrue(cache.sample(2, 2, 2, TEST_ZOOM_SEED, first) == BIOME_A, "Initial cell");
        test.assertTrue(cache.sample(5, 5, 5, TEST_ZOOM_SEED, first) == BIOME_A, "Same cell");
        test.assertTrue(cache.sample(5, 5, 5, TEST_ZOOM_SEED, second) == BIOME_B, "Stale uniform result");
        test.succeed();
    }

    @GameTest
    public void jitterSites(GameTestHelper test) {

        var jitter = new Vector3f();
        for (long seed : new long[]{0, TEST_ZOOM_SEED, -1}) {
            for (int i = -512; i < 512; i++) {
                var block = BiomeJitterHelper.sampleJittered(i, -i, 3 * i, seed, BlockPos::new);
                BiomeJitterHelper.getJitter(seed, i, -i, 3 * i, jitter);
                test.assertTrue(block.getX() == 4 * i + (int) (2 + 4 * jitter.x)
                    && block.getY() == -4 * i + (int) (2 + 4 * jitter.y)
                    && block.getZ() == 12 * i + (int) (2 + 4 * jitter.z), "Site alignment at " + block);
            }
        }

        test.succeed();
    }

    private static Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {

        if ((quartY + quartX - quartZ) * 4 < TEST_HEIGHT / 2) {
            return BIOME_C;
        }

        if ((quartX + quartZ) * 4 > TEST_WIDTH) {
            return BIOME_B;
        }

        return BIOME_A;
    }
}
