package com.whichonespink.rtg.surface.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public final class SurfaceBiomeLookupTest {

    private static final BlockPos PLAINS = new BlockPos(2, 2, 2);
    private static final BlockPos CAVE = new BlockPos(2, -6, 2);
    private static final BlockPos BORDER = new BlockPos(1, 2, 2);

    @GameTest
    public void verticalCellsAndMixedBorders(GameTestHelper test) {

        var lookup = new SurfaceBiomeLookup();
        var source = new Source(test);
        test.assertTrue(lookup.uniformBiome(source, PLAINS) == source.plains, "Surface cell");
        test.assertTrue(lookup.uniformBiome(source, CAVE) == source.cave, "Same column below the surface");
        test.assertTrue(lookup.uniformBiome(source, BORDER) == null, "Mixed cells require seeded selection");
        int samples = source.samples;
        test.assertTrue(lookup.uniformBiome(source, PLAINS) == source.plains, "Revisited surface cell");
        test.assertTrue(lookup.uniformBiome(source, CAVE) == source.cave, "Revisited cave cell");
        test.assertTrue(lookup.uniformBiome(source, BORDER) == null, "Revisited mixed cell");
        test.assertTrue(source.samples == samples, "Non-consecutive lookups should reuse all three cells");
        test.succeed();
    }

    @GameTest
    public void collidingCells(GameTestHelper test) {

        var lookup = new SurfaceBiomeLookup();
        var source = new Source(test);
        // Shifted quart coordinates (-2, 0, 2) and (0, 0, 0) have the same slot.
        var west = new BlockPos(-6, 2, 10);
        test.assertTrue(lookup.uniformBiome(source, PLAINS) == source.plains, "Initial cell");
        test.assertTrue(lookup.uniformBiome(source, west) == source.cave, "Collision checks the full horizontal key");
        test.assertTrue(lookup.uniformBiome(source, PLAINS) == source.plains, "Revisit after eviction");
        test.succeed();
    }

    @GameTest
    public void sourceAndBuildIsolation(GameTestHelper test) {

        var lookup = new SurfaceBiomeLookup();
        var first = new Source(test);
        var second = new Source(test);
        second.inverted = true;
        test.assertTrue(lookup.uniformBiome(first, PLAINS) == first.plains, "Original source");
        test.assertTrue(lookup.uniformBiome(first, CAVE) == first.cave, "Original cave");
        test.assertTrue(lookup.uniformBiome(second, CAVE) == second.plains, "Source change clears last cell");
        test.assertTrue(lookup.uniformBiome(second, PLAINS) == second.cave, "Source change clears older entries");
        test.assertTrue(lookup.uniformBiome(first, PLAINS) == first.plains, "Returning to original source");

        int samples = first.samples;
        var nextBuild = new SurfaceBiomeLookup();
        test.assertTrue(nextBuild.uniformBiome(first, PLAINS) == first.plains, "Independent surface build");
        test.assertTrue(first.samples > samples, "New builds must sample their own cells");
        test.succeed();
    }

    private static final class Source implements BiomeManager.NoiseBiomeSource {

        private final Holder<Biome> plains;
        private final Holder<Biome> cave;
        private boolean inverted;
        private int samples;

        private Source(GameTestHelper test) {

            var biomes = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
            plains = biomes.getOrThrow(Biomes.PLAINS);
            cave = biomes.getOrThrow(Biomes.LUSH_CAVES);
        }

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            samples++;
            boolean underground = x < 0 || y < 0;
            return underground != inverted ? cave : plains;
        }
    }
}
