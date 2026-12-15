package com.whichonespink.rtg.compat.wilderwild;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.terrain.sampling.NativeNoiseCache;

/**
 * WW biome availability and surface replacements; native surface and feature definitions are retained.
 */
public final class WilderWildBiomes {

    private static final class Rules {

        private static final Map<String, List<String>> HOSTS = load();
        private static final List<String> CAVES = loadCaves();
    }

    public static boolean owns(String biome) {

        return biome.startsWith("wilderwild:");
    }

    public static boolean cave(String id) {

        return id.equals("wilderwild:frozen_caves") || id.equals("wilderwild:magmatic_caves")
            || id.equals("wilderwild:mesoglea_caves");
    }

    public static boolean cavesEnabled() {

        return !Rules.CAVES.isEmpty();
    }

    public static boolean caveEnabled(String id) {

        return Rules.CAVES.contains(id);
    }

    private static List<String> loadCaves() {

        if (!RtgPlatform.isModLoaded("wilderwild")) {
            return List.of();
        }

        Map<String, List<String>> enabled = new LinkedHashMap<>();
        add(enabled, "caves", "frozen_caves", "magmatic_caves", "mesoglea_caves");
        return enabled.getOrDefault("caves", List.of());
    }

    public static void collect(Map<String, Holder<Biome>> biomes, HolderGetter<Biome> registry) {

        for (String id : Rules.CAVES) {
            var key = ResourceKey.create(Registries.BIOME, Identifier.parse(id));
            biomes.put(id, registry.getOrThrow(key));
        }

        for (var alternatives : Rules.HOSTS.values()) {
            for (String id : alternatives) {
                var key = ResourceKey.create(Registries.BIOME, Identifier.parse(id));
                biomes.put(id, registry.getOrThrow(key));
            }
        }
    }

    public static BiomeChoice replace(Climate.Sampler sampler, int x, int z, BiomeChoice original,
                                      PlacementDefinitions definitions) {

        String host = original.biome();
        if (host.startsWith("minecraft:")) {
            host = host.substring(10);
        }

        var alternatives = Rules.HOSTS.get(host);
        if (alternatives == null) {
            return original;
        }

        double temperature = NativeNoiseCache.compute(sampler, sampler.temperature(), x, z);
        if ((host.equals("river") || host.equals("beach")) && temperature < 0.2) {
            return original;
        }

        double humidity = NativeNoiseCache.compute(sampler, sampler.humidity(), x, z);
        long seed = 0;
        var routing = RiverRouting.find(sampler.weirdness());
        if (routing != null && routing.woodlands() != null) {
            seed = routing.woodlands().species().seed();
        }

        long region = RegionalChoice.key(seed ^ 0x57494c444552L, x, z, temperature, humidity);
        double best = score(region, host, 1);
        String selected = original.biome();
        for (String id : alternatives) {
            if (definitions.excluded(id)) {
                continue;
            }

            double weight = 1;
            if (id.equals("wilderwild:oasis")) {
                weight = 0.15;
            }
            else if (id.equals("wilderwild:temperate_rainforest")) {
                weight = Math.clamp(1 + humidity, 0.25, 1.75);
            }

            double score = score(region, id, weight);
            if (score < best) {
                best = score;
                selected = id;
            }
        }

        if (selected.equals(original.biome())) {
            return original;
        }

        return new BiomeChoice(selected, original.family(), "Wilder Wild replacement of " + original.biome());
    }

    private static double score(long region, String id, double weight) {

        long hash = RegionalChoice.mix(region ^ id.hashCode());
        double uniform = ((hash >>> 11) + 0.5) * 0x1.0p-53;
        return -Math.log(uniform) / weight;
    }

    private static Map<String, List<String>> load() {

        if (!RtgPlatform.isModLoaded("wilderwild")) {
            return Map.of();
        }

        Map<String, List<String>> hosts = new LinkedHashMap<>();
        add(hosts, "forest", "maple_forest", "sparse_forest", "semi_birch_forest");
        add(hosts, "flower_forest", "flower_field");
        add(hosts, "birch_forest", "dark_birch_forest");
        add(hosts, "old_growth_birch_forest", "old_growth_birch_taiga");
        add(hosts, "dark_forest", "old_growth_dark_forest");
        add(hosts, "jungle", "birch_jungle", "rainforest");
        add(hosts, "sparse_jungle", "sparse_birch_jungle");
        add(hosts, "taiga", "mixed_forest", "dark_taiga", "dying_mixed_forest", "birch_taiga", "dying_forest");
        add(hosts, "old_growth_spruce_taiga", "temperate_rainforest");
        add(hosts, "snowy_taiga", "snowy_dying_forest", "snowy_dying_mixed_forest", "snowy_old_growth_pine_taiga");
        add(hosts, "snowy_plains", "tundra");
        add(hosts, "savanna", "arid_savanna", "parched_forest");
        add(hosts, "desert", "oasis", "arid_forest");
        add(hosts, "swamp", "cypress_wetlands");
        add(hosts, "beach", "warm_beach");
        add(hosts, "river", "warm_river");
        return Map.copyOf(hosts);
    }

    private static void add(Map<String, List<String>> hosts, String host, String... biomes) {

        List<String> enabled = new ArrayList<>();
        try {
            var config = Class.forName("net.frozenblock.wilderwild.config.WWWorldgenConfig");
            var entryType = Class.forName("net.frozenblock.lib.config.v2.entry.ConfigEntry");
            var get = entryType.getMethod("get");
            for (String biome : biomes) {
                var entry = config.getField(biome.toUpperCase(Locale.ROOT) + "_GENERATION").get(null);
                if (Boolean.TRUE.equals(get.invoke(entry))) {
                    enabled.add("wilderwild:" + biome);
                }
            }
        }
        catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot read Wilder Wild biome generation settings", failure);
        }

        if (!enabled.isEmpty()) {
            hosts.put(host, List.copyOf(enabled));
        }
    }

    private WilderWildBiomes() {

    }
}
