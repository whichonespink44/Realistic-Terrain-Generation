package com.whichonespink.rtg.biome;

import java.util.HashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.placement.BiomePlacement;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.biolith.BiolithBiomes;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.surface.biome.BiomeJitterHelper;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Checks optional replacement placement against Biolith's own decisions and RTG's shared queries.
 */
public final class BiolithBridgeTest {

    @GameTest(maxTicks = 1200)
    public void replacements(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var forest = registry.getOrThrow(Biomes.FOREST);
        if (!BiolithBiomes.available()) {
            test.assertTrue(!Boolean.getBoolean("rtg.testBiolithRequired"),
                "The compatibility run must actually load Biolith");
            test.assertTrue(BiolithBiomes.replace(-10, 32, 20, forest) == forest,
                "Absent Biolith preserves holder identity");
            test.succeed();
            return;
        }

        test.assertTrue(BiolithBiomes.ready(), "Biolith has initialized its world state");
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        long seed = test.getLevel().getSeed();
        long zoomSeed = BiomeManager.obfuscateSeed(seed);
        var sampler = RandomState.create(compiled.settings(), compiled.noises(), seed).sampler();
        var source = new RtgBiomeSource(new FixedBiomeSource(forest), Holder.direct(compiled.settings()));
        source.bindPlacement(PlacementDefinitions.baseline(), registry, seed);
        var base = new BiomePlacement();
        var seen = new HashSet<String>();
        int changed = 0;
        var excludedIds = new HashSet<String>();
        for (var biome : source.possibleBiomes()) {
            String id = biome.unwrapKey().orElseThrow().identifier().toString();
            if (id.startsWith("promenade:") || id.startsWith("terrestria:")) {
                excludedIds.add(id);
            }
        }

        var excluded = new RtgBiomeSource(new FixedBiomeSource(forest), Holder.direct(compiled.settings()));
        excluded.bindPlacement(PlacementDefinitions.baseline().withExclusions(excludedIds, "minecraft:plains"), registry, seed);
        var forced = new RtgBiomeSource(new FixedBiomeSource(forest), Holder.direct(compiled.settings()));
        forced.bindPlacement(PlacementDefinitions.baseline(), registry, seed);
        forced.applyWorldSettings(new WorldLayoutSettings(true, "forest"));
        for (int x = -4096; x <= 4096; x += 128) {
            for (int z = -4096; z <= 4096; z += 128) {
                var site = BiomeJitterHelper.sampleJittered(x >> 2, 32, z >> 2, zoomSeed, BlockPos::new);
                var original = base.choose(sampler, site.getX(), site.getY(), site.getZ());
                String id = original.biome();
                if (!id.contains(":")) {
                    id = "minecraft:" + id;
                }

                var holder = registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(id)));
                var expected = BiolithBiomes.replace(x >> 2, 32, z >> 2, holder);
                var actual = source.getNoiseBiome(x >> 2, 32, z >> 2, sampler);
                test.assertTrue(actual == expected, "RTG retains Biolith's replacement decision");
                String selected = actual.unwrapKey().orElseThrow().identifier().toString();
                var surface = BiomeIds.canonical(source.choice(sampler, x, 128, z).biome());
                test.assertTrue(source.naturalSurfaceBiome(x, z, sampler).equals(surface),
                    "Natural surface queries retain the grid placement");
                test.assertTrue(source.possibleBiomes().contains(actual), "Replacement belongs to possible biome set");
                var choice = source.choice(sampler, site.getX(), site.getY(), site.getZ());
                test.assertTrue(choice.family().equals(original.family()),
                    "Replacement retains RTG terrain family");
                test.assertTrue(forced.getNoiseBiome(x >> 2, 32, z >> 2, sampler) == forest,
                    "An explicitly forced biome is not replaced");
                var filtered = excluded.getNoiseBiome(x >> 2, 32, z >> 2, sampler);
                test.assertTrue(!excludedIds.contains(filtered.unwrapKey().orElseThrow().identifier().toString()),
                    "Excluded replacements cannot return through the bridge");
                seen.add(selected.split(":")[0]);
                if (actual != holder) {
                    changed++;
                }
            }
        }

        for (String mod : new String[]{"promenade", "terrestria"}) {
            if (RtgPlatform.isModLoaded(mod)) {
                test.assertTrue(seen.contains(mod), "Sample includes " + mod + " replacements");
            }
        }

        test.assertTrue(changed > 0, "Installed biome mods produce replacement samples");
        System.out.println("BIOLITH BRIDGE replacements=" + changed + " namespaces=" + seen);
        test.succeed();
    }
}

