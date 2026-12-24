package com.whichonespink.rtg;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.config.BiomeExclusions;

/**
 * Checks biome exclusions and protected fallbacks against a running world's placement definitions.
 *
 * <p>Samples surface and cave choices after applying exclusions, checks malformed IDs and exhausted candidates,
 * and verifies that filtering doesn't mutate the shared baseline.
 */
public final class GenerationPolicyTest {

    public static void run(MinecraftServer server) {

        var world = server.overworld();
        var generator = (NoiseBasedChunkGenerator) world.getChunkSource().getGenerator();
        var source = (RtgBiomeSource) generator.getBiomeSource();
        var registry = server.registryAccess().lookupOrThrow(Registries.BIOME);
        var baseline = source.placementDefinitions();
        require(BiomeExclusions.defaults().apply(baseline, registry) == baseline,
            "Empty exclusions preserve the original compiled rules");
        var invalid = new BiomeExclusions(Set.of("missing:unknown", "Not A Valid ID"), "minecraft:lush_caves")
            .apply(baseline, registry);
        require(invalid == baseline, "Unknown exclusions and cave fallback safely retain defaults");
        require(new BiomeExclusions(Set.of(), "Not A Valid ID").apply(baseline, registry) == baseline,
            "Malformed fallback identifiers cannot interrupt startup");
        var excluded = new HashSet<>(baseline.biomeIds());
        excluded.add("minecraft:plains");
        var rules = new BiomeExclusions(excluded, "minecraft:plains").apply(baseline, registry);
        require(!rules.excluded("plains"), "Fallback cannot exclude itself");
        require(rules.fingerprint().length() == 64 && !rules.fingerprint().equals(baseline.fingerprint()),
            "Config policies participate in bounded cache identity");
        var context = new PlacementContext() {

            public long regionKey() {

                return 1234;
            }

            public double value(Signal signal) {

                return 0;
            }
        };

        // Exercise both native and modded cave catalogues with every cave excluded.
        rules.definition("cave_lush_hosts", PlacementCatalogue.class).select(context);
        var filtered = new RtgBiomeSource(source, generator.generatorSettings(), registry);
        filtered.bindPlacement(rules, registry, world.getSeed());
        var sampler = world.getChunkSource().randomState().sampler();
        var caveIds = new HashSet<String>(Set.of("minecraft:deep_dark", "minecraft:lush_caves",
            "minecraft:dripstone_caves", "minecraft:sulfur_caves"));
        for (String id : baseline.definition("biome_relationships",
            com.whichonespink.rtg.biome.placement.definition.BiomeRelationships.class).group("underground_variants")) {
            caveIds.add(BiomeIds.canonical(id));
        }

        var noCaves = new RtgBiomeSource(source, generator.generatorSettings(), registry);
        noCaves.bindPlacement(new BiomeExclusions(caveIds, "minecraft:plains").apply(baseline, registry), registry, world.getSeed());
        int caves = 0;
        for (int x = -2048; x <= 2048; x += 256) {
            for (int z = -2048; z <= 2048; z += 256) {
                for (int y : new int[]{-40, 20, 100, 320}) {
                    var original = source.choice(sampler, x, y, z);
                    var choice = filtered.choice(sampler, x, y, z);
                    require(!rules.excluded(choice.biome()), "Excluded biome cannot escape final routing");
                    require(BiomeIds.canonical(choice.biome()).equals("minecraft:plains"),
                        "Exhausted candidates use the protected fallback");
                    if (original.family().equals("V")) {
                        require(noCaves.choice(sampler, x, y, z).biome().equals(
                                noCaves.choice(sampler, x, 320, z).biome()),
                            "Excluded caves inherit the column's non-cave biome");
                        caves++;
                    }
                }
            }
        }

        require(caves > 0, "Sample covers cave exclusions as well as surface choices");
        require(!baseline.excluded("forest"), "Filtered world cannot mutate its baseline");
        System.out.println("SMOKE PASS: generation exclusions, protected fallback and cave routing");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
