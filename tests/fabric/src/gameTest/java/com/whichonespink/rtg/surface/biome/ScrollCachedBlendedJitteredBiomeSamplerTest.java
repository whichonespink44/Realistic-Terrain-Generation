package com.whichonespink.rtg.surface.biome;

import com.whichonespink.rtg.noise.OpenSimplex2S;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;

public class ScrollCachedBlendedJitteredBiomeSamplerTest {

    private static final int TEST_WIDTH = 16, TEST_HEIGHT = 128;
    private static final double TEST_SURFACE_NOISE_FREQUENCY_XZ = 1.0 / 32.0;
    private static final double TEST_SURFACE_NOISE_FREQUENCY_Y = 1.0 / 64.0;
    private static final int TEST_DEEP_SURFACE_DEPTH = 12;
    private static final long TEST_ZOOM_SEED = 54321;

    private static final Holder<Biome> BIOME_A = new Holder.Direct<>(new Biome.BiomeBuilder().temperature(0.1f).downfall(0.3f).specialEffects(new BiomeSpecialEffects.Builder().waterColor(0x123456).build()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build(), DataComponentMap.EMPTY);
    private static final Holder<Biome> BIOME_B = new Holder.Direct<>(new Biome.BiomeBuilder().temperature(0.1f).downfall(0.2f).specialEffects(new BiomeSpecialEffects.Builder().waterColor(0x654321).build()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build(), DataComponentMap.EMPTY);
    private static final Holder<Biome> BIOME_C = new Holder.Direct<>(new Biome.BiomeBuilder().temperature(0.5f).downfall(0.4f).specialEffects(new BiomeSpecialEffects.Builder().waterColor(0xABCDEF).build()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build(), DataComponentMap.EMPTY);

    @GameTest
    public void cacheConsistency(GameTestHelper test) {

        ScrollCachedBlendedJitteredBiomeSampler single = new ScrollCachedBlendedJitteredBiomeSampler();
        ScrollCachedBlendedJitteredBiomeSampler.Multi multi = new ScrollCachedBlendedJitteredBiomeSampler.Multi();

        for (int z = 0; z < TEST_WIDTH; z++) {
            for (int x = 0; x < TEST_WIDTH; x++) {
                boolean airAbove = true;
                int surfaceDepthRemaining = 0;
                for (int y = TEST_HEIGHT; y >= 0; y--) {

                    double density = OpenSimplex2S.noise3_ImproveXZ(1234, x * TEST_SURFACE_NOISE_FREQUENCY_XZ, y * TEST_SURFACE_NOISE_FREQUENCY_Y, z * TEST_SURFACE_NOISE_FREQUENCY_XZ);
                    if (density > 0) {

                        if (airAbove || surfaceDepthRemaining > 0) {
                            ScrollCachedBlendedJitteredBiomeSampler oneOff = new ScrollCachedBlendedJitteredBiomeSampler();

                            var oneOffResult = oneOff.sample(x, y, z, TEST_ZOOM_SEED, ScrollCachedBlendedJitteredBiomeSamplerTest::getNoiseBiome);
                            var singleResult = single.sample(x, y, z, TEST_ZOOM_SEED, ScrollCachedBlendedJitteredBiomeSamplerTest::getNoiseBiome);
                            var multiResult = multi.sample(x, y, z, TEST_ZOOM_SEED, ScrollCachedBlendedJitteredBiomeSamplerTest::getNoiseBiome);

                            if (singleResult != oneOffResult) {
                                test.fail(String.format("Single-cached biome != one-off evaluation at %d,%d,%d", x, y, z));
                            }
                            if (multiResult != singleResult) {
                                test.fail(String.format("Multi-cached biome != single-cached biome at %d,%d,%d", x, y, z));
                            }

                            if (oneOffResult == BIOME_B) {
                                surfaceDepthRemaining = TEST_DEEP_SURFACE_DEPTH;
                            }
                        }

                        if (surfaceDepthRemaining > 0) {
                            surfaceDepthRemaining--;
                        }

                        airAbove = false;
                    } else {
                        surfaceDepthRemaining = 0;
                        airAbove = true;
                    }

                }
            }
        }

        test.succeed();
    }

    private static Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        if ((quartY + quartX - quartZ) * 4 < TEST_HEIGHT / 2) return BIOME_C;
        if ((quartX + quartZ) * 4 > TEST_WIDTH) return BIOME_B;
        return BIOME_A;
    }

}
