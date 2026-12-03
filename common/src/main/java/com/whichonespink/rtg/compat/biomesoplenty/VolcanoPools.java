package com.whichonespink.rtg.compat.biomesoplenty;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;

/**
 * Identifies Biomes O' Plenty's extra surface lava pools and checks their volcano containment.
 *
 * <p>The current ChunkDecorationContext identifies the native feature being placed. The containment test
 * covers every four-block biome cell that native biome zoom could select within the lake envelope.
 * LakeProtectionMixin uses these checks to prevent volcano pools from spilling into neighbouring biomes.
 */
public final class VolcanoPools {

    private static final ResourceKey<Biome> VOLCANO = ResourceKey.create(Registries.BIOME,
        Identifier.parse("biomesoplenty:volcano"));

    public static boolean nativePool(WorldGenLevel level) {

        var frame = ChunkDecorationContext.CURRENT.get();
        return frame != null && frame.level == level && "biomesoplenty:lake_lava_surface_extra".equals(frame.feature);
    }

    public static boolean insideVolcano(WorldGenLevel level, BlockPos origin) {

        // Include every quart cell native biome zoom can select in the 16 x 8 x 16 lake envelope.
        for (int x = (origin.getX() - 10) >> 2; x <= ((origin.getX() + 5) >> 2) + 1; x++) {
            for (int z = (origin.getZ() - 10) >> 2; z <= ((origin.getZ() + 5) >> 2) + 1; z++) {
                for (int y = (origin.getY() - 6) >> 2; y <= ((origin.getY() + 1) >> 2) + 1; y++) {
                    if (!level.getNoiseBiome(x, y, z).is(VOLCANO)) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private VolcanoPools() {

    }
}
