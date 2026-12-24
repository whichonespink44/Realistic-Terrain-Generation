package com.whichonespink.rtg.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.noise.WoodlandFields;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.surface.biome.BiomeJitterHelper;

/**
 * Checks quart coordinates, holder identity and forced biomes against the active placement pipeline.
 */
final class ProfileBiomeSelectionTest {

    static void run(GameTestHelper test) {

        var level = test.getLevel();
        var registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
        var key = ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse("rtg:baseline_v1/terrain"));
        var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key);
        var fallback = new FixedBiomeSource(registry.getOrThrow(Biomes.BASALT_DELTAS));
        var selected = RtgBiomeSource.select(fallback, settings);
        test.assertTrue(selected instanceof RtgBiomeSource, "Bundled terrain selects the RTG biome source");
        var source = (RtgBiomeSource) selected;
        long seed = 1234567L;
        long zoomSeed = BiomeManager.obfuscateSeed(seed);
        source.bindPlacement(PlacementDefinitions.baseline(), registry, seed);

        var noises = level.registryAccess().lookupOrThrow(Registries.NOISE);
        var sampler = RandomState.create(settings.value(), noises, seed).sampler();
        var routing = RiverRouting.find(sampler.weirdness());
        test.assertTrue(routing != null && WoodlandFields.seeded(seed).equals(routing.woodlands()),
            "Bundled terrain seeds woodland fields for biome selection");

        for (int x : new int[]{-513, -1, 0, 3, 4, 1027}) {
            int z = 31 - x;
            int qx = Math.floorDiv(x, 4);
            int qz = Math.floorDiv(z, 4);
            for (int y : new int[]{-16, 10, 20, 32, 40}) {
                var site = BiomeJitterHelper.sampleJittered(qx, y, qz, zoomSeed, BlockPos::new);
                var choice = source.choice(sampler, site.getX(), site.getY(), site.getZ());
                String id = BiomeIds.canonical(choice.biome());
                var biome = ResourceKey.create(Registries.BIOME, Identifier.parse(id));
                test.assertTrue(source.getNoiseBiome(qx, y, qz, sampler) == registry.getOrThrow(biome),
                    "Quart selection returns the registered holder for " + id);
                if (y == 32) {
                    String surface = BiomeIds.canonical(source.choice(sampler, qx * 4, 128, qz * 4).biome());
                    test.assertTrue(source.naturalSurfaceBiome(x, z, sampler).equals(surface),
                        "Surface queries use the containing quart at block height 128");
                }
            }
        }

        source.applyWorldSettings(new WorldLayoutSettings(true, "plains"));
        test.assertTrue(source.getNoiseBiome(3, 2, 1, null) == registry.getOrThrow(Biomes.PLAINS),
            "Forced biomes bypass noise sampling and fallback selection");
    }
}
