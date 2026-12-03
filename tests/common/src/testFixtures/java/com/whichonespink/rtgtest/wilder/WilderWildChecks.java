package com.whichonespink.rtgtest.wilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.BiomePlacement;
import com.whichonespink.rtg.compat.wilderwild.WilderWildBiomes;
import com.whichonespink.rtg.compat.wilderwild.WilderWildCaves;
import com.whichonespink.rtg.generation.RiverPassageQueries;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.NativeNoiseCache;

public final class WilderWildChecks {

    public static void run(MinecraftServer server) {

        try {
            var level = server.overworld();
            var generator = level.getChunkSource().getGenerator();
            if (!(generator.getBiomeSource() instanceof RtgBiomeSource source)) {
                throw new IllegalStateException("Expected an RTG world");
            }

            var sampler = level.getChunkSource().randomState().sampler();
            var definitions = source.placementDefinitions();
            var placement = new BiomePlacement(definitions, null);
            Map<String, String> locations = new TreeMap<>();
            Map<String, int[]> positions = new TreeMap<>();
            Map<String, Integer> namespaces = new TreeMap<>();
            StringBuilder samples = new StringBuilder();
            long signature = 0;
            for (int x = -24000; x <= 24000; x += 192) {
                for (int z = -24000; z <= 24000; z += 192) {
                    var actual = source.getNoiseBiome(x >> 2, 80, z >> 2, sampler);
                    String id = actual.unwrapKey().orElseThrow().identifier().toString();
                    signature = signature * 31 + id.hashCode();
                    samples.append(id).append('\n');
                    String namespace = actual.unwrapKey().orElseThrow().identifier().getNamespace();
                    namespaces.merge(namespace, 1, Integer::sum);
                    if (!WilderWildBiomes.owns(id)) {
                        continue;
                    }

                    var host = placement.choose(sampler, x, 320, z, source.aridRegions());
                    if (id.equals("wilderwild:birch_taiga") || id.equals("wilderwild:dying_forest")) {
                        require(host.biome().equals("taiga"), "Taiga variant used a different host");
                    }
                    else if (id.equals("wilderwild:flower_field")) {
                        require(host.biome().equals("flower_forest"), "Flower Field used a different host");
                    }

                    var expected = WilderWildBiomes.replace(sampler, x, z, host, definitions);
                    require(id.equals(expected.biome()), "Unexpected WW placement " + id + " at " + x + "," + z);
                    if (id.equals("wilderwild:warm_beach") || id.equals("wilderwild:warm_river")) {
                        require(NativeNoiseCache.compute(sampler, sampler.temperature(), x, z) >= 0.2,
                            "Warm water biome in cool climate");
                    }

                    require(source.possibleBiomes().contains(actual), "Biome omitted from possible set: " + id);
                    locations.putIfAbsent(id, "/tp @s " + x + " 140 " + z);
                    positions.putIfAbsent(id, new int[]{x, z});
                }
            }

            require(locations.size() == Integer.getInteger("rtg.wilderExpected", 27),
                "Expected enabled WW surface biomes, found " + locations.keySet());
            if (Boolean.getBoolean("rtg.wilderDisableOasis")) {
                require(!locations.containsKey("wilderwild:oasis"), "Disabled Oasis generated");
            }

            for (String mod : new String[]{"biomesoplenty", "promenade", "terrestria"}) {
                require(!RtgPlatform.isModLoaded(mod) || namespaces.containsKey(mod),
                    "Missing companion biomes: " + mod);
            }

            System.out.println("WILDER SURVEY PASS: " + locations.size() + " biomes; namespaces " + namespaces);
            var excluded = definitions.withExclusions(locations.keySet(), "minecraft:plains");
            for (var entry : positions.entrySet()) {
                int x = entry.getValue()[0];
                int z = entry.getValue()[1];
                BiomeChoice host = placement.choose(sampler, x, 320, z, source.aridRegions());
                require(!WilderWildBiomes.owns(WilderWildBiomes.replace(sampler, x, z, host, excluded).biome()),
                    "Excluded biome selected");
                if (!Boolean.getBoolean("rtg.wilderSkipChunks")) {
                    level.getChunk(x >> 4, z >> 4);
                    System.out.println("WILDER CHUNK PASS: " + entry.getKey());
                }
            }

            StringBuilder report = new StringBuilder("Seed: " + level.getSeed() + "\nSignature: " + signature + "\n");
            for (var entry : locations.entrySet()) {
                report.append(entry.getKey()).append(": ").append(entry.getValue()).append('\n');
            }

            checkCaves(server, source);
            Files.writeString(Path.of("wilder-samples.txt"), samples);
            Files.writeString(Path.of("wilder-locations.txt"), report);
            Files.writeString(Path.of("wilder-completed.txt"), "PASS");
            System.out.println("WILDER CHECK PASS: " + locations.size() + " biomes; signature " + signature);
        }
        catch (Exception failure) {
            throw new IllegalStateException("Wilder Wild check failed", failure);
        }
        finally {
            server.halt(false);
        }
    }

    private static void checkCaves(MinecraftServer server, RtgBiomeSource source) throws Exception {

        var level = server.overworld();
        var sampler = level.getChunkSource().randomState().sampler();
        var definitions = source.placementDefinitions();
        var placement = new BiomePlacement(definitions, null);
        Map<String, int[]> sites = new TreeMap<>();
        int riverSamples = 0;
        for (int x = -24000; x <= 24000; x += 384) {
            for (int z = -24000; z <= 24000; z += 384) {
                double height = placement.surfaceHeight(sampler, x, z);
                for (int y : new int[]{-48, -24, 0, 32, 64, 96, 128, 160}) {
                    var actual = source.getNoiseBiome(x >> 2, y >> 2, z >> 2, sampler);
                    String id = actual.unwrapKey().orElseThrow().identifier().toString();
                    if (RiverPassageQueries.freshwater(sampler, x, y, z, 63)) {
                        riverSamples++;
                        require(!WilderWildBiomes.cave(id), "Cave biome replaced an underground river");
                    }

                    if (!WilderWildBiomes.cave(id)) {
                        continue;
                    }

                    require(height - y >= 24, "Cave biome reached the surface");
                    require(source.possibleBiomes().contains(actual), "Cave absent from possible biomes");
                    if (id.equals("wilderwild:magmatic_caves")) {
                        require(y < -16 && height - y >= 40, "Magmatic cave too shallow");
                    }
                    else if (id.equals("wilderwild:mesoglea_caves")) {
                        require(height < 63 && y < 39, "Mesoglea cave outside marine underground");
                    }

                    sites.putIfAbsent(id, new int[]{x, y, z});
                }
            }
        }

        require(sites.size() == (Boolean.getBoolean("rtg.wilderDisableCaves") ? 0 : 3),
            "Unexpected enabled WW cave biomes: " + sites.keySet());
        require(riverSamples > 0, "No underground river priority samples");
        var excluded = definitions.withExclusions(sites.keySet(), "minecraft:plains");
        StringBuilder report = new StringBuilder("Seed: " + level.getSeed() + "\n");
        for (var entry : sites.entrySet()) {
            int[] site = entry.getValue();
            int x = site[0], y = site[1], z = site[2];
            var signals = TerrainSignals.sample(sampler, x, z);
            double height = placement.surfaceHeight(sampler, x, z);
            var ordinary = new BiomeChoice("plains", "L", "Fixture host");
            require(WilderWildCaves.select(sampler, x, y, z, signals, height, 63, ordinary, excluded) == ordinary,
                "Excluded cave selected");
            var deepDark = new BiomeChoice("deep_dark", "V", "Fixture protected host");
            require(WilderWildCaves.select(sampler, x, y, z, signals, height, 63, deepDark, definitions) == deepDark,
                "Deep Dark replaced");
            var chunk = level.getChunk(x >> 4, z >> 4);
            Map<String, Integer> blocks = new TreeMap<>();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            BlockPos entrance = null;
            int nearest = Integer.MAX_VALUE;
            for (int bx = x; bx < x + 16; bx++) {
                for (int bz = z; bz < z + 16; bz++) {
                    for (int by = -60; by < Math.min(256, height); by++) {
                        String biome = chunk.getNoiseBiome(bx >> 2, by >> 2, bz >> 2)
                            .unwrapKey().orElseThrow().identifier().toString();
                        if (!biome.equals(entry.getKey())) {
                            continue;
                        }

                        var state = chunk.getBlockState(pos.set(bx, by, bz));
                        if (state.isAir() && chunk.getBlockState(pos.above()).isAir() && Math.abs(by - y) < nearest) {
                            entrance = pos.immutable();
                            nearest = Math.abs(by - y);
                        }

                        String block = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                        if (block.startsWith("wilderwild:") || block.contains("ice")) {
                            blocks.merge(block, 1, Integer::sum);
                        }
                    }
                }
            }

            require(!blocks.isEmpty(), "No native cave materials generated in " + entry.getKey());
            if (entrance != null) {
                x = entrance.getX();
                y = entrance.getY();
                z = entrance.getZ();
            }

            report.append(entry.getKey()).append(": /tp @s ").append(x).append(' ').append(y)
                .append(' ').append(z).append("\nBlocks: ").append(blocks).append('\n');
            System.out.println("WILDER CAVE CHUNK PASS: " + entry.getKey() + " " + blocks);
        }

        Files.writeString(Path.of("wilder-caves.txt"), report);
        System.out.println("WILDER CAVES PASS: " + sites.size() + "; river samples " + riverSamples);
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private WilderWildChecks() {

    }
}
