package com.whichonespink.rtg.decoration.feature.tree.species.bertholletia;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Adapts the registered vanilla mega-jungle feature to RTG's tree placement interface.
 * It checks access at the corners of the expected neighbourhood, resolves the feature from the
 * world's registry, and seeds its RandomSource from one value drawn from the caller's Random.
 *
 * <p>Vanilla owns the shape, height and survival checks. This path writes through the configured
 * feature rather than TreeCanvas, so RTG's procedural height, palette and foliage controls aren't
 * applied. The result reports success or rejection without counting placed blocks.
 */
public final class TreeBertholletiaExcelsa {

    private static final ResourceKey<ConfiguredFeature<?, ?>> KEY = ResourceKey.create(Registries.CONFIGURED_FEATURE, Identifier.parse("minecraft:mega_jungle_tree"));

    public static TreeType.Result generate(WorldGenLevel world, BlockPos origin, Random random) {

        // Fail before generation if the normal vanilla tree footprint lacks writable neighbouring chunks.
        for (int x : new int[]{-14, 14}) {
            for (int z : new int[]{-14, 14}) {
                if (!TreeWorldAccess.safe(world, origin.offset(x, 0, z))) {
                    return new TreeType.Result(false, "Unavailable tree neighbourhood", 0);
                }
            }
        }

        var entry = world.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).get(KEY);
        if (entry.isEmpty()) {
            return new TreeType.Result(false, "Missing native mega-jungle feature", 0);
        }

        boolean success = entry.get().value().place(world, world.getLevel().getChunkSource().getGenerator(), RandomSource.create(random.nextLong()), origin);
        return new TreeType.Result(success, success ? "Native mega-jungle feature generated" : "Native tree rejected site", 0);
    }

    private TreeBertholletiaExcelsa() {

    }
}
