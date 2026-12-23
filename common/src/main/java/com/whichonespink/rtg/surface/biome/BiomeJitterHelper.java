package com.whichonespink.rtg.surface.biome;

import net.minecraft.core.QuartPos;
import net.minecraft.util.LinearCongruentialGenerator;

import org.joml.Vector3f;

/**
 * Mirrors the jitter in net.minecraft.world.level.biome.BiomeManager.getFiddle()
 */
public class BiomeJitterHelper {

    public static final int BLOCK_XYZ_OFFSET = QuartPos.SIZE / 2;
    private static final double JITTER_MAGNITUDE = 1.0; // 0.9 in vanilla BiomeManager, but incomplete cellular jitter is a noise smell, so we use 1.0.
    private static final int JITTER_HASH_BIT_START = 24;
    private static final int JITTER_HASH_BIT_COUNT = 10;
    private static final int JITTER_HASH_BIT_SHIFTED = 1 << JITTER_HASH_BIT_COUNT;
    private static final int JITTER_HASH_BIT_MASK = JITTER_HASH_BIT_SHIFTED - 1;

    // Matches net.minecraft.world.level.biome.BiomeManager.getFiddle, but with configurable JITTER_MAGNITUDE
    private static double getAxisJitter(long hash) {
        long hashBits = (hash >> JITTER_HASH_BIT_START) & JITTER_HASH_BIT_MASK;
        return hashBits * (JITTER_MAGNITUDE / JITTER_HASH_BIT_SHIFTED) - 0.5 * JITTER_MAGNITUDE;
    }

    // Cleaner for block offsetting when the result would be floored anyway. Assumes JITTER_MAGNITUDE == 1.0
    private static int getAxisJitterInt(long hash) {
        return ((int)(hash >> (JITTER_HASH_BIT_START + JITTER_HASH_BIT_COUNT - QuartPos.BITS)) & QuartPos.MASK) - 2;
    }

    public static <T> T sampleJittered(int quartX, int quartY, int quartZ, long seed, BlockCoordinateSampler<T> source) {
        long hash = LinearCongruentialGenerator.next(seed, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        hash = LinearCongruentialGenerator.next(hash, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        int jz = getAxisJitterInt(hash) - BLOCK_XYZ_OFFSET;
        hash = LinearCongruentialGenerator.next(hash, seed);
        int jy = getAxisJitterInt(hash) - BLOCK_XYZ_OFFSET;
        hash = LinearCongruentialGenerator.next(hash, seed);
        int jx = getAxisJitterInt(hash) - BLOCK_XYZ_OFFSET;
        return source.sample(QuartPos.toBlock(quartX) - jx, QuartPos.toBlock(quartY) - jy, QuartPos.toBlock(quartZ) - jz);
    }

    public static Vector3f getJitter(long seed, int quartX, int quartY, int quartZ, Vector3f jitter) {
        long hash = LinearCongruentialGenerator.next(seed, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        hash = LinearCongruentialGenerator.next(hash, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        double jz = getAxisJitter(hash);
        hash = LinearCongruentialGenerator.next(hash, seed);
        double jy = getAxisJitter(hash);
        hash = LinearCongruentialGenerator.next(hash, seed);
        double jx = getAxisJitter(hash);
        return jitter.set(jx, jy, jz);
    }

    @FunctionalInterface
    public interface BlockCoordinateSampler<T> {
        T sample(int xBlock, int yBlock, int zBlock);
    }

}
