package com.whichonespink.rtg.generation;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.Rtg;

/** Recognises RTG noise settings and resolves the corresponding versioned resource keys. */
public final class GenerationIdentity {

    private static final Identifier TERRAIN = Rtg.id("baseline_v1/terrain");

    public static boolean rtg(Holder<NoiseGeneratorSettings> settings) {

        return settings.is(TERRAIN);
    }

    public static boolean rtg(ChunkGenerator generator) {

        return generator instanceof NoiseBasedChunkGenerator noiseGenerator && rtg(
            noiseGenerator.generatorSettings());
    }

    public static boolean rtg(BiomeManager.NoiseBiomeSource noiseBiomeSource) {
        return switch(noiseBiomeSource) {
            case WorldGenRegion worldGenRegion -> switch (worldGenRegion.getChunkSource()) {
                case ServerChunkCache serverChunkCache -> rtg(serverChunkCache);
                default -> false;
            };
            // case ServerLevel serverLevel ->
            // case ClientLevel ->
            default -> false;
        };
    }

    public static boolean rtg(ServerChunkCache serverChunkCache) {
        return rtg(serverChunkCache.getGenerator());
    }

    public static boolean bundled(ChunkGenerator generator) {

        return rtg(generator);
    }

    public static String canonical(String id) {

        return id.replace("rtg:baseline_v1/terrain/", "rtg:terrain/");
    }

    public static <T> ResourceKey<T> key(ChunkGenerator generator, ResourceKey<T> key) {

        if (!rtg(generator)) {
            return key;
        }

        return ResourceKey.create(key.registryKey(), Rtg.id("baseline_v1/" + key.identifier().getPath()));
    }

    private GenerationIdentity() {

    }
}
