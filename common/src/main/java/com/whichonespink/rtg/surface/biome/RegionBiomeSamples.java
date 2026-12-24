package com.whichonespink.rtg.surface.biome;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkDependencies;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Only read stored biomes where this generation step guarantees them.
 */
public record RegionBiomeSamples(WorldGenRegion region, ChunkDependencies dependencies, boolean liveCenter)
    implements BiomeManager.NoiseBiomeSource {

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {

        int distance = region.getCenter().getChessboardDistance(QuartPos.toSection(x), QuartPos.toSection(z));
        if (distance < dependencies.size() && dependencies.get(distance).isOrAfter(ChunkStatus.BIOMES)) {
            return region.getNoiseBiome(x, y, z);
        }

        return region.getUncachedNoiseBiome(x, y, z);
    }
}
