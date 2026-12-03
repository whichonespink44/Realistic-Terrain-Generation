package com.whichonespink.rtg.generation;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.Rtg;

/**
 * Recognises RTG generators by their noise-settings registry keys and selects matching resource keys.
 * The ordinary terrain key and the versioned bundled-baseline key are both recognised.
 *
 * <p>Bundled generators use baseline_v1 resources, while ordinary generators keep the supplied key.
 * Canonical terrain IDs remove that versioned prefix for comparisons. These checks identify registered
 * settings, not the biome source's terrain mode or the currently enabled protection policies.
 */
public final class GenerationIdentity {

    public static boolean rtg(Holder<NoiseGeneratorSettings> settings) {

        return settings.unwrapKey().map(k -> k.identifier().toString()).filter(s -> s.equals("rtg:terrain") || s.equals("rtg:baseline_v1/terrain")).isPresent();
    }

    public static boolean rtg(ChunkGenerator generator) {

        return generator instanceof NoiseBasedChunkGenerator noiseGenerator && rtg(
            noiseGenerator.generatorSettings());
    }

    public static boolean bundled(ChunkGenerator generator) {

        return generator instanceof NoiseBasedChunkGenerator noiseGenerator && noiseGenerator.generatorSettings().unwrapKey().map(k -> k.identifier().toString().equals("rtg:baseline_v1/terrain")).orElse(false);
    }

    public static String canonical(String id) {

        return id.replace("rtg:baseline_v1/terrain/", "rtg:terrain/");
    }

    public static <T> ResourceKey<T> key(ChunkGenerator generator, ResourceKey<T> legacy) {

        return bundled(generator) ? ResourceKey.create(legacy.registryKey(), Rtg.id("baseline_v1/" + legacy.identifier().getPath())) : legacy;
    }

    private GenerationIdentity() {

    }
}
