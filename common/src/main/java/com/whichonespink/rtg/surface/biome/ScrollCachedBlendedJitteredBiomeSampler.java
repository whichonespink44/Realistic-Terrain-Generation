package com.whichonespink.rtg.surface.biome;

import java.lang.ref.WeakReference;
import java.util.Arrays;

import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;

public class ScrollCachedBlendedJitteredBiomeSampler {

    public static final int SAMPLE_RADIUS = 2;
    public static final int SAMPLE_WIDTH = SAMPLE_RADIUS * 2 + 1;
    private static final int BIOME_SAMPLE_COUNT = SAMPLE_WIDTH * SAMPLE_WIDTH * SAMPLE_WIDTH;
    private static final int FALLOFF_RADIUS_SQUARED = 3;

    private static final int INITIAL_BIOME_CAPACITY = 8;
    public static final int INVALID_BIOME_INDEX = -1;

    private final int[] contributors = new int[BIOME_SAMPLE_COUNT];
    private final Context context = new Context();
    private final BiomeSampleData biomeSampleData = new BiomeSampleData(BIOME_SAMPLE_COUNT);
    @SuppressWarnings("unchecked")
    private Holder<Biome>[] indexedBiomes = (Holder<Biome>[]) new Holder<?>[INITIAL_BIOME_CAPACITY];

    private Holder<Biome> knownSingleBiome = null;
    private int biomeEntryCount;
    private int[] biomeUsageCounts = new int[INITIAL_BIOME_CAPACITY];
    private float[] biomeWeights = new float[INITIAL_BIOME_CAPACITY];

    // Sentinel outside the range of quart coordinates.
    private int xQuartBaseCurrent = Integer.MIN_VALUE >> 1;
    private int yQuartBaseCurrent = Integer.MIN_VALUE >> 1;
    private int zQuartBaseCurrent = Integer.MIN_VALUE >> 1;

    private int xIndexScrolledCenter, yIndexScrolledCenter, zIndexScrolledCenter;
    private int xIndexScrolledBase, yIndexScrolledBase, zIndexScrolledBase;

    public Holder<Biome> sample(int xBlock, int yBlock, int zBlock, long biomeZoomSeed,
                                BiomeManager.NoiseBiomeSource noiseBiomeSource) {

        if (context.changed(noiseBiomeSource, biomeZoomSeed)) {
            invalidate();
        }

        // Convert block positions to cell-centred coordinates.
        xBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;
        yBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;
        zBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;

        int xQuartBase = xBlock >> QuartPos.BITS;
        int yQuartBase = yBlock >> QuartPos.BITS;
        int zQuartBase = zBlock >> QuartPos.BITS;

        float xDeltaQuart = (xBlock - (xQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);
        float yDeltaQuart = (yBlock - (yQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);
        float zDeltaQuart = (zBlock - (zQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);

        return sample(
            xQuartBase, yQuartBase, zQuartBase,
            xDeltaQuart, yDeltaQuart, zDeltaQuart,
            biomeZoomSeed, noiseBiomeSource
        );
    }

    private Holder<Biome> sample(int xQuartBase, int yQuartBase, int zQuartBase, float xDeltaQuart,
                                 float yDeltaQuart, float zDeltaQuart, long biomeZoomSeed, BiomeManager.NoiseBiomeSource noiseBiomeSource) {

        int xQuartBaseDelta = xQuartBase - xQuartBaseCurrent;
        int yQuartBaseDelta = yQuartBase - yQuartBaseCurrent;
        int zQuartBaseDelta = zQuartBase - zQuartBaseCurrent;

        if (Math.abs(xQuartBaseDelta) >= SAMPLE_WIDTH || Math.abs(yQuartBaseDelta) >= SAMPLE_WIDTH
            || Math.abs(zQuartBaseDelta) >= SAMPLE_WIDTH) {

            // No overlap, so refresh scroll and repopulate entire cache
            xIndexScrolledCenter = yIndexScrolledCenter = zIndexScrolledCenter = SAMPLE_RADIUS;
            xIndexScrolledBase = yIndexScrolledBase = zIndexScrolledBase = 0;
            biomeEntryCount = 0;
            knownSingleBiome = null;
            Arrays.fill(biomeUsageCounts, 0);
            Arrays.fill(indexedBiomes, null);
            fillRegion(0, 0, 0, SAMPLE_WIDTH, SAMPLE_WIDTH, SAMPLE_WIDTH, xQuartBase - SAMPLE_RADIUS,
                yQuartBase - SAMPLE_RADIUS, zQuartBase - SAMPLE_RADIUS, biomeZoomSeed, noiseBiomeSource, false);

        }
        else if (xQuartBaseDelta != 0 || yQuartBaseDelta != 0 || zQuartBaseDelta != 0) {

            // Reposition center and update only what's needed.
            xIndexScrolledCenter = wrapOnce(xIndexScrolledCenter + xQuartBaseDelta);
            yIndexScrolledCenter = wrapOnce(yIndexScrolledCenter + yQuartBaseDelta);
            zIndexScrolledCenter = wrapOnce(zIndexScrolledCenter + zQuartBaseDelta);
            xIndexScrolledBase = wrapOnce(xIndexScrolledBase + xQuartBaseDelta);
            yIndexScrolledBase = wrapOnce(yIndexScrolledBase + yQuartBaseDelta);
            zIndexScrolledBase = wrapOnce(zIndexScrolledBase + zQuartBaseDelta);
            scrollUpdateData(xQuartBase, yQuartBase, zQuartBase, xQuartBaseDelta, yQuartBaseDelta, zQuartBaseDelta,
                biomeZoomSeed, noiseBiomeSource);

        }

        // Now we're up to date.
        xQuartBaseCurrent = xQuartBase;
        yQuartBaseCurrent = yQuartBase;
        zQuartBaseCurrent = zQuartBase;

        // If all biome samples are the same biome, there can be no other winner.
        if (knownSingleBiome != null) {
            return knownSingleBiome;
        }

        // Otherwise perform falloff sum.
        Arrays.fill(biomeWeights, 0);
        int count = 0;
        for (int cx = -SAMPLE_RADIUS, cz = -SAMPLE_RADIUS, cy = -SAMPLE_RADIUS,
             xIndex = xIndexScrolledBase, yIndex = yIndexScrolledBase, zIndex = zIndexScrolledBase; ; ) {

            int iBiomeData = indexBiomeSampleDataFromBaseCorner(xIndex, yIndex, zIndex);

            float jx = biomeSampleData.xJitter(iBiomeData);
            float jy = biomeSampleData.yJitter(iBiomeData);
            float jz = biomeSampleData.zJitter(iBiomeData);
            float distanceSquared = Mth.square(xDeltaQuart - jx - cx) + Mth.square(yDeltaQuart - jy - cy)
                + Mth.square(zDeltaQuart - jz - cz);

            if (distanceSquared < FALLOFF_RADIUS_SQUARED) {
                float falloffBase = FALLOFF_RADIUS_SQUARED - distanceSquared;
                float falloff = falloffBase * falloffBase * falloffBase;
                int iBiome = biomeSampleData.biomeIndex(iBiomeData);
                if (biomeWeights[iBiome] == 0) {
                    contributors[count++] = iBiome;
                }

                biomeWeights[iBiome] += falloff;
            }

            cx++;
            xIndex++;
            if (xIndex >= SAMPLE_WIDTH) {
                xIndex -= SAMPLE_WIDTH;
            }

            if (cx <= SAMPLE_RADIUS) {
                continue;
            }

            cx = -SAMPLE_RADIUS;
            xIndex = xIndexScrolledBase;

            cz++;
            zIndex++;
            if (zIndex >= SAMPLE_WIDTH) {
                zIndex -= SAMPLE_WIDTH;
            }

            if (cz <= SAMPLE_RADIUS) {
                continue;
            }

            cz = -SAMPLE_RADIUS;
            zIndex = zIndexScrolledBase;

            cy++;
            yIndex++;
            if (yIndex >= SAMPLE_WIDTH) {
                yIndex -= SAMPLE_WIDTH;
            }

            if (cy > SAMPLE_RADIUS) {
                break;
            }
        }

        // Exact ties go to the first contributor in spatial order, independent of cache slots.
        int winner = contributors[0];
        for (int i = 1; i < count; i++) {
            int candidate = contributors[i];
            if (biomeWeights[candidate] > biomeWeights[winner]) {
                winner = candidate;
            }
        }

        return indexedBiomes[winner];
    }

    private void invalidate() {

        xQuartBaseCurrent = Integer.MIN_VALUE >> 1;
        knownSingleBiome = null;
        Arrays.fill(indexedBiomes, null);
    }

    private static final class Context {

        private WeakReference<BiomeManager.NoiseBiomeSource> source;
        private long seed;

        private boolean changed(BiomeManager.NoiseBiomeSource current, long zoomSeed) {

            // A live chunk can have its biomes replaced without changing the region or seed.
            if (current instanceof RegionBiomeSamples samples && samples.liveCenter()) {
                source = null;
                return true;
            }

            if (source != null && source.refersTo(current) && seed == zoomSeed) {
                return false;
            }

            source = new WeakReference<>(current);
            seed = zoomSeed;
            return true;
        }
    }

    private void scrollUpdateData(int xQuartBase, int yQuartBase, int zQuartBase, int xQuartBaseDelta,
                                  int yQuartBaseDelta, int zQuartBaseDelta, long biomeZoomSeed, BiomeManager.NoiseBiomeSource noiseBiomeSource) {

        // Relative to new <x,y,z>QuartCenterOffsetIntoData and <x,y,z>QuartBase
        final int xIndexStartRelativeForY = -SAMPLE_RADIUS;
        final int yIndexStartRelativeForY = yQuartBaseDelta > 0 ? (SAMPLE_RADIUS + 1) - yQuartBaseDelta : -SAMPLE_RADIUS;
        final int zIndexStartRelativeForY = -SAMPLE_RADIUS;
        final int xLayerCountForY = SAMPLE_WIDTH;
        final int yLayerCountForY = Math.abs(yQuartBaseDelta);
        final int zLayerCountForY = SAMPLE_WIDTH;

        // Fill missing Y layers
        if (yLayerCountForY != 0) {
            final int xIndexStartForY = wrapOnce(xIndexStartRelativeForY + xIndexScrolledCenter);
            final int yIndexStartForY = wrapOnce(yIndexStartRelativeForY + yIndexScrolledCenter);
            final int zIndexStartForY = wrapOnce(zIndexStartRelativeForY + zIndexScrolledCenter);
            final int xQuartStartForY = xQuartBase + xIndexStartRelativeForY;
            final int yQuartStartForY = yQuartBase + yIndexStartRelativeForY;
            final int zQuartStartForY = zQuartBase + zIndexStartRelativeForY;
            fillRegion(
                xIndexStartForY, yIndexStartForY, zIndexStartForY,
                xLayerCountForY, yLayerCountForY, zLayerCountForY,
                xQuartStartForY, yQuartStartForY, zQuartStartForY,
                biomeZoomSeed, noiseBiomeSource, true
            );
        }

        // Relative to new <x,y,z>QuartCenterOffsetIntoData and <x,y,z>QuartBase
        final int xIndexStartRelativeForZ = -SAMPLE_RADIUS;
        final int yIndexStartRelativeForZ = -SAMPLE_RADIUS - Math.min(yQuartBaseDelta, 0);
        final int zIndexStartRelativeForZ = zQuartBaseDelta > 0 ? (SAMPLE_RADIUS + 1) - zQuartBaseDelta : -SAMPLE_RADIUS;
        final int xLayerCountForZ = SAMPLE_WIDTH;
        final int yLayerCountForZ = SAMPLE_WIDTH - yLayerCountForY;
        final int zLayerCountForZ = Math.abs(zQuartBaseDelta);

        // Fill missing Z layers, excluding cells already filled by Y
        if (zLayerCountForZ != 0 && yLayerCountForZ != 0) {
            final int xIndexStartForZ = wrapOnce(xIndexStartRelativeForZ + xIndexScrolledCenter);
            final int yIndexStartForZ = wrapOnce(yIndexStartRelativeForZ + yIndexScrolledCenter);
            final int zIndexStartForZ = wrapOnce(zIndexStartRelativeForZ + zIndexScrolledCenter);
            final int xQuartStartForZ = xQuartBase + xIndexStartRelativeForZ;
            final int yQuartStartForZ = yQuartBase + yIndexStartRelativeForZ;
            final int zQuartStartForZ = zQuartBase + zIndexStartRelativeForZ;
            fillRegion(
                xIndexStartForZ, yIndexStartForZ, zIndexStartForZ,
                xLayerCountForZ, yLayerCountForZ, zLayerCountForZ,
                xQuartStartForZ, yQuartStartForZ, zQuartStartForZ,
                biomeZoomSeed, noiseBiomeSource, true
            );
        }

        // Relative to new <x,y,z>QuartCenterOffsetIntoData and <x,y,z>QuartBase
        final int xIndexStartRelativeForX = xQuartBaseDelta > 0 ? (SAMPLE_RADIUS + 1) - xQuartBaseDelta : -SAMPLE_RADIUS;
        final int yIndexStartRelativeForX = -SAMPLE_RADIUS - Math.min(yQuartBaseDelta, 0);
        final int zIndexStartRelativeForX = -SAMPLE_RADIUS - Math.min(zQuartBaseDelta, 0);
        final int xLayerCountForX = Math.abs(xQuartBaseDelta);
        final int yLayerCountForX = SAMPLE_WIDTH - yLayerCountForY;
        final int zLayerCountForX = SAMPLE_WIDTH - zLayerCountForZ;

        // Fill missing X layers, excluding cells already filled by Y,X
        if (xLayerCountForX != 0 && zLayerCountForX != 0 && yLayerCountForX != 0) {
            final int xIndexStartForX = wrapOnce(xIndexStartRelativeForX + xIndexScrolledCenter);
            final int yIndexStartForX = wrapOnce(yIndexStartRelativeForX + yIndexScrolledCenter);
            final int zIndexStartForX = wrapOnce(zIndexStartRelativeForX + zIndexScrolledCenter);
            final int xQuartStartForX = xQuartBase + xIndexStartRelativeForX;
            final int yQuartStartForX = yQuartBase + yIndexStartRelativeForX;
            final int zQuartStartForX = zQuartBase + zIndexStartRelativeForX;
            fillRegion(
                xIndexStartForX, yIndexStartForX, zIndexStartForX,
                xLayerCountForX, yLayerCountForX, zLayerCountForX,
                xQuartStartForX, yQuartStartForX, zQuartStartForX,
                biomeZoomSeed, noiseBiomeSource, true
            );
        }
    }

    private void fillRegion(int xIndexStart, int yIndexStart, int zIndexStart, int xCount, int yCount, int zCount,
                            int xQuartStart, int yQuartStart, int zQuartStart, long biomeZoomSeed,
                            BiomeManager.NoiseBiomeSource noiseBiomeSource, boolean unmarkOldBiomes) {

        Vector3f quartJitter = new Vector3f();

        for (int xIndex = xIndexStart, zIndex = zIndexStart, yIndex = yIndexStart, dx = 0, dy = 0, dz = 0; ; ) {

            BiomeJitterHelper.getJitter(biomeZoomSeed, xQuartStart + dx, yQuartStart + dy, zQuartStart + dz,
                quartJitter);
            int iBiomeData = indexBiomeSampleDataFromBaseCorner(xIndex, yIndex, zIndex);
            Holder<Biome> biome = noiseBiomeSource.getNoiseBiome(xQuartStart + dx, yQuartStart + dy, zQuartStart + dz);

            if (unmarkOldBiomes) {
                int iBiomeOld = biomeSampleData.biomeIndex(iBiomeData);
                if (indexedBiomes[iBiomeOld] != biome) { // Avoid unnecessary back-and-forth
                    unmarkBiomeUsage(iBiomeOld);
                    int iBiome = getOrCreateBiomeIndex(biome);
                    biomeSampleData.setBiomeIndex(iBiomeData, iBiome);
                }
            }
            else {
                int iBiome = getOrCreateBiomeIndex(biome);
                biomeSampleData.setBiomeIndex(iBiomeData, iBiome);
            }

            biomeSampleData.setXJitter(iBiomeData, quartJitter.x);
            biomeSampleData.setYJitter(iBiomeData, quartJitter.y);
            biomeSampleData.setZJitter(iBiomeData, quartJitter.z);

            dx++;
            xIndex++;
            if (xIndex >= SAMPLE_WIDTH) {
                xIndex -= SAMPLE_WIDTH;
            }

            if (dx < xCount) {
                continue;
            }

            dx = 0;
            xIndex = xIndexStart;

            dz++;
            zIndex++;
            if (zIndex >= SAMPLE_WIDTH) {
                zIndex -= SAMPLE_WIDTH;
            }

            if (dz < zCount) {
                continue;
            }

            dz = 0;
            zIndex = zIndexStart;

            dy++;
            yIndex++;
            if (yIndex >= SAMPLE_WIDTH) {
                yIndex -= SAMPLE_WIDTH;
            }

            if (dy >= yCount) {
                break;
            }
        }
    }

    private int getOrCreateBiomeIndex(Holder<Biome> biome) {

        int iBiomeTarget = INVALID_BIOME_INDEX, iBiome = 0;
        for (int biomeCount = 0; biomeCount < biomeEntryCount && iBiome < capacity(); iBiome++) {
            Holder<Biome> biomeHere = indexedBiomes[iBiome];
            if (biomeHere == biome) {
                biomeUsageCounts[iBiome] += 1;
                if (biomeUsageCounts[iBiome] == BIOME_SAMPLE_COUNT) {
                    knownSingleBiome = biomeHere;
                }

                return iBiome;
            }
            else if (biomeHere != null && biomeUsageCounts[iBiome] > 0) {
                biomeCount++;
            }
            else if (iBiomeTarget < 0) {
                iBiomeTarget = iBiome;
            }
        }

        if (iBiomeTarget < 0) {
            iBiomeTarget = iBiome;
        }

        if (iBiomeTarget >= capacity()) {
            grow();
        }

        indexedBiomes[iBiomeTarget] = biome;
        biomeUsageCounts[iBiomeTarget] = 1;
        biomeEntryCount++;
        return iBiomeTarget;
    }

    private void unmarkBiomeUsage(int iBiome) {

        if (biomeUsageCounts[iBiome] == BIOME_SAMPLE_COUNT) {
            knownSingleBiome = null;
        }

        biomeUsageCounts[iBiome] -= 1;
        if (biomeUsageCounts[iBiome] > 0) {
            return;
        }

        indexedBiomes[iBiome] = null;
        biomeEntryCount--;
    }

    private int capacity() {

        return indexedBiomes.length;
    }

    private void grow() {

        int newCapacity = capacity() * 3 / 2 + 1;
        @SuppressWarnings("unchecked") Holder<Biome>[] indexedBiomesNew = (Holder<Biome>[]) new Holder<?>[newCapacity];
        int[] biomeCacheCountsNew = new int[newCapacity];
        float[] biomeWeightsNew = new float[newCapacity];
        System.arraycopy(indexedBiomes, 0, indexedBiomesNew, 0, capacity());
        System.arraycopy(biomeUsageCounts, 0, biomeCacheCountsNew, 0, capacity());
        System.arraycopy(biomeWeights, 0, biomeWeightsNew, 0, capacity());
        indexedBiomes = indexedBiomesNew;
        biomeUsageCounts = biomeCacheCountsNew;
        biomeWeights = biomeWeightsNew;
    }

    private static int indexBiomeSampleDataFromBaseCorner(int xQuart, int yQuart, int zQuart) {

        return xQuart + SAMPLE_WIDTH * (zQuart + SAMPLE_WIDTH * yQuart);
    }

    private static int wrapOnce(int axisSampleIndex) {

        if (axisSampleIndex < 0) {
            axisSampleIndex += SAMPLE_WIDTH;
        }
        else if (axisSampleIndex >= SAMPLE_WIDTH) {
            axisSampleIndex -= SAMPLE_WIDTH;
        }

        return axisSampleIndex;
    }

    private static final class BiomeSampleData {

        private static final int ENTRY_INDEX_BIOME_INDEX = 0;
        private static final int ENTRY_INDEX_X_JITTER = 1;
        private static final int ENTRY_INDEX_Y_JITTER = 2;
        private static final int ENTRY_INDEX_Z_JITTER = 3;
        private static final int ENTRY_SIZE = 4;

        private int[] data;

        public BiomeSampleData(int size) {

            data = new int[ENTRY_SIZE * size];
        }

        public int biomeIndex(int index) {

            return data[index * ENTRY_SIZE + ENTRY_INDEX_BIOME_INDEX];
        }

        public float xJitter(int index) {

            return Float.intBitsToFloat(data[index * ENTRY_SIZE + ENTRY_INDEX_X_JITTER]);
        }

        public float yJitter(int index) {

            return Float.intBitsToFloat(data[index * ENTRY_SIZE + ENTRY_INDEX_Y_JITTER]);
        }

        public float zJitter(int index) {

            return Float.intBitsToFloat(data[index * ENTRY_SIZE + ENTRY_INDEX_Z_JITTER]);
        }

        public void setBiomeIndex(int index, int value) {

            data[index * ENTRY_SIZE + ENTRY_INDEX_BIOME_INDEX] = value;
        }

        public void setXJitter(int index, float value) {

            data[index * ENTRY_SIZE + ENTRY_INDEX_X_JITTER] = Float.floatToIntBits(value);
        }

        public void setYJitter(int index, float value) {

            data[index * ENTRY_SIZE + ENTRY_INDEX_Y_JITTER] = Float.floatToIntBits(value);
        }

        public void setZJitter(int index, float value) {

            data[index * ENTRY_SIZE + ENTRY_INDEX_Z_JITTER] = Float.floatToIntBits(value);
        }
    }

    public static final class Multi {

        private static final int INSTANCE_COUNT = 4;
        public static final ThreadLocal<Multi> CURRENT = ThreadLocal.withInitial(Multi::new);

        private final Context context = new Context();
        private final long[] uniformKeys = new long[8 * 8 * 32];
        @SuppressWarnings("unchecked")
        private final Holder<Biome>[] uniform = (Holder<Biome>[]) new Holder<?>[uniformKeys.length];
        private int lastIndex = 0;

        private ScrollCachedBlendedJitteredBiomeSampler[] instances
            = new ScrollCachedBlendedJitteredBiomeSampler[INSTANCE_COUNT];

        public Multi() {

            for (int i = 0; i < instances.length; i++) {
                instances[i] = new ScrollCachedBlendedJitteredBiomeSampler();
            }
        }

        public Holder<Biome> sample(int xBlock, int yBlock, int zBlock, long biomeZoomSeed,
                                    BiomeManager.NoiseBiomeSource noiseBiomeSource) {

            if (context.changed(noiseBiomeSource, biomeZoomSeed)) {
                for (var instance : instances) {
                    instance.invalidate();
                }

                Arrays.fill(uniform, null);
                lastIndex = 0;
            }

            // Convert block positions to cell-centred coordinates.
            xBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;
            yBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;
            zBlock -= BiomeJitterHelper.BLOCK_XYZ_OFFSET;

            int xQuartBase = xBlock >> QuartPos.BITS;
            int yQuartBase = yBlock >> QuartPos.BITS;
            int zQuartBase = zBlock >> QuartPos.BITS;

            float xDeltaQuart = (xBlock - (xQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);
            float yDeltaQuart = (yBlock - (yQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);
            float zDeltaQuart = (zBlock - (zQuartBase << QuartPos.BITS)) * (1.0f / QuartPos.SIZE);

            int slot = (xQuartBase & 7) | ((zQuartBase & 7) << 3) | ((yQuartBase & 31) << 6);
            long key = BlockPos.asLong(xQuartBase, yQuartBase, zQuartBase);
            if (uniform[slot] != null && uniformKeys[slot] == key) {
                return uniform[slot];
            }

            int iInstance = lastIndex;
            ScrollCachedBlendedJitteredBiomeSampler instance;
            for (int remaining = INSTANCE_COUNT; ; ) {
                instance = instances[iInstance];

                remaining--;
                if (remaining <= 0) {
                    break;
                }

                int xQuartBaseDelta = xQuartBase - instance.xQuartBaseCurrent;
                int yQuartBaseDelta = yQuartBase - instance.yQuartBaseCurrent;
                int zQuartBaseDelta = zQuartBase - instance.zQuartBaseCurrent;

                // Found overlap. Reuse.
                if (Math.abs(xQuartBaseDelta) < SAMPLE_WIDTH && Math.abs(yQuartBaseDelta) < SAMPLE_WIDTH
                    && Math.abs(zQuartBaseDelta) < SAMPLE_WIDTH) {
                    break;
                }

                iInstance++;
                if (iInstance >= INSTANCE_COUNT) {
                    iInstance -= INSTANCE_COUNT;
                }
            }

            lastIndex = iInstance;
            Holder<Biome> answer = instance.sample(xQuartBase, yQuartBase, zQuartBase, xDeltaQuart, yDeltaQuart, zDeltaQuart,
                biomeZoomSeed, noiseBiomeSource);

            // A uniform neighbourhood has the same winner throughout this cell.
            if (instance.knownSingleBiome != null) {
                uniform[slot] = answer;
                uniformKeys[slot] = key;
            }

            return answer;
        }

    }
}
