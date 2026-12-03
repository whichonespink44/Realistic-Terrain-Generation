package com.whichonespink.rtg.decoration.nativefeature;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;

/**
 * Decides whether a native feature is allowed by the active biome recipe.
 *
 * <p>The current chunk context supplies the placed-feature id and decoration stage. Without that context,
 * a known feature id or an eligible surface stage, this policy leaves the call allowed.
 *
 * <p>Global restoration switches take precedence over recipe suppression. Otherwise the biome at the
 * actual placement position selects the recipe. Separate generation-protection hooks can still reject
 * the configured feature.
 */
public final class NativeFeaturePolicy {

    private static final int BIOME_RADIUS = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES)
        .directDependencies().getRadiusOf(ChunkStatus.BIOMES);

    public static boolean allowed(WorldGenLevel level, BlockPos position) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.feature == null || !BiomeRecipe.surfaceStage(frame.stage)) {
            return true;
        }

        if (frame.stage == 4 && !BiomeRecipe.surfaceStructure(frame.feature)) {
            return true;
        }

        if ((frame.generationPolicies.features().restores(frame.feature)
            || frame.generationPolicies.exposure().restores(frame.feature))) {
            return true;
        }

        if (frame.nativeBiomes == null) {
            frame.nativeBiomes = level.getBiomeManager().withDifferentSource(new AvailableBiomes(level));
        }

        var key = frame.nativeBiomes.getBiome(position).unwrapKey();
        String biome = "";
        if (key.isPresent()) {
            biome = key.get().identifier().toString();
        }

        return frame.book.recipe(biome).allows(biome, frame.feature, frame.stage);
    }

    private record AvailableBiomes(WorldGenLevel level) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            int chunkX = QuartPos.toSection(x);
            int chunkZ = QuartPos.toSection(z);
            // Outer decoration dependencies contain structures, but may not contain biomes yet.
            if (level instanceof WorldGenRegion region
                && region.getCenter().getChessboardDistance(chunkX, chunkZ) > BIOME_RADIUS) {
                return level.getUncachedNoiseBiome(x, y, z);
            }

            if (!level.hasChunk(chunkX, chunkZ)) {
                return level.getUncachedNoiseBiome(x, y, z);
            }

            return level.getNoiseBiome(x, y, z);
        }
    }

}
