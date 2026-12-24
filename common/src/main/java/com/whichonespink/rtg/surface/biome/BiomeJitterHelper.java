package com.whichonespink.rtg.surface.biome;

import org.joml.Vector3f;

import net.minecraft.core.QuartPos;
import net.minecraft.util.LinearCongruentialGenerator;

/**
 * Mirrors the jitter in net.minecraft.world.level.biome.BiomeManager.getFiddle()
 */
public class BiomeJitterHelper {

    public static final int BLOCK_XYZ_OFFSET = QuartPos.SIZE / 2;
    private static final double JITTER_MAGNITUDE = 1.0;
    private static final int JITTER_HASH_BIT_START = 24;
    private static final int JITTER_HASH_BIT_COUNT = 10;
    private static final int JITTER_HASH_BIT_SHIFTED = 1 << JITTER_HASH_BIT_COUNT;
    private static final int JITTER_HASH_BIT_MASK = JITTER_HASH_BIT_SHIFTED - 1;

    // Matches net.minecraft.world.level.biome.BiomeManager.getFiddle, but with configurable JITTER_MAGNITUDE
    private static double getAxisJitter(long hash) {

        long hashBits = (hash >> JITTER_HASH_BIT_START) & JITTER_HASH_BIT_MASK;
        return hashBits * (JITTER_MAGNITUDE / JITTER_HASH_BIT_SHIFTED) - 0.5 * JITTER_MAGNITUDE;
    }

    // Floor the same cell-centred site used by the weighted distance calculation.
    private static int blockOffset(long hash) {

        return (int) Math.floor(BLOCK_XYZ_OFFSET + QuartPos.SIZE * getAxisJitter(hash));
    }

    // Share horizontal sites across heights so terrain samples can be reused within a column.
    public static <T> T sampleJittered(int quartX, int quartY, int quartZ, long seed, BlockCoordinateSampler<T> source) {

        long hash = siteHash(seed, quartX, 0, quartZ);
        long vertical = LinearCongruentialGenerator.next(siteHash(seed, quartX, quartY, quartZ), seed);
        int jz = blockOffset(hash);
        hash = LinearCongruentialGenerator.next(hash, seed);
        int jy = blockOffset(vertical);
        hash = LinearCongruentialGenerator.next(hash, seed);
        int jx = blockOffset(hash);
        return source.sample(QuartPos.toBlock(quartX) + jx, QuartPos.toBlock(quartY) + jy, QuartPos.toBlock(quartZ) + jz);
    }

    public static Vector3f getJitter(long seed, int quartX, int quartY, int quartZ, Vector3f jitter) {

        long hash = siteHash(seed, quartX, 0, quartZ);
        long vertical = LinearCongruentialGenerator.next(siteHash(seed, quartX, quartY, quartZ), seed);
        double jz = getAxisJitter(hash);
        hash = LinearCongruentialGenerator.next(hash, seed);
        double jy = getAxisJitter(vertical);
        hash = LinearCongruentialGenerator.next(hash, seed);
        double jx = getAxisJitter(hash);
        return jitter.set(jx, jy, jz);
    }

    private static long siteHash(long seed, int quartX, int quartY, int quartZ) {

        long hash = LinearCongruentialGenerator.next(seed, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        hash = LinearCongruentialGenerator.next(hash, quartX);
        hash = LinearCongruentialGenerator.next(hash, quartY);
        hash = LinearCongruentialGenerator.next(hash, quartZ);
        return hash;
    }

    @FunctionalInterface
    public interface BlockCoordinateSampler<T> {

        T sample(int xBlock, int yBlock, int zBlock);
    }

}
