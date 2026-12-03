package com.whichonespink.rtg.workbench.nursery;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;

/**
 * Captures a real tree in checked empty sky, then removes the temporary staging blocks.
 */
public final class TreeSpecimenCapture {

    public static final long SEED = 0x4E555253455259L;

    public record Snapshot(TreeType tree, Map<BlockPos, BlockState> blocks, long elapsedNanos) {

        public Snapshot {

            blocks = Map.copyOf(blocks);
        }
    }

    public static Snapshot capture(ServerLevel world, BlockPos centre, TreeType tree) {

        TreeBrushSettings.Variant variant = TreeBrushSettings.Variant.defaults(tree);
        return capture(world, centre, variant, (variant.minHeight() + variant.maxHeight()) / 2, SEED);
    }

    public static Snapshot capture(ServerLevel world, BlockPos centre, TreeBrushSettings.Variant variant,
                                   int height, long seed) {

        TreeType tree = variant.generator();
        if (height < variant.minHeight() || height > variant.maxHeight()) {
            throw new IllegalArgumentException("Sample size must be within the variant range");
        }

        if (!world.getServer().isSameThread()) {
            throw new IllegalStateException("Capture must run on the server thread");
        }

        long started = System.nanoTime();
        int radius = tree.nurseryRadius(height, variant.trunkShare());
        if (variant.roots() != null) {
            radius = Math.max(radius, Math.max(variant.roots().branchLength() + 6,
                variant.roots().maxRootHeight() * 2 + 3));
        }

        radius += 2;
        int depth = 3;
        if (tree == TreeType.RHIZOPHORA_MUCRONATA) {
            depth = 14;
        }
        else if (tree.ceiba()) {
            depth = 8;
        }

        int top = 80;
        if (tree == TreeType.PINUS_MONTICOLA) {
            top = Math.max(top, height * 4 + 4);
        }

        BlockPos origin = new BlockPos(centre.getX(), world.getMaxY() - top - 2, centre.getZ());
        BlockPos low = origin.offset(-radius, -depth, -radius);
        BlockPos high = origin.offset(radius, top, radius);
        for (int x = low.getX() >> 4; x <= high.getX() >> 4; x++) {
            for (int z = low.getZ() >> 4; z <= high.getZ() >> 4; z++) {
                if (!world.hasChunk(x, z)) {
                    throw new IllegalStateException("Wait for nearby chunks to load before capturing");
                }
            }
        }

        if (!world.getEntities(null, new AABB(low.getX(), low.getY(), low.getZ(), high.getX() + 1, high.getY() + 1, high.getZ() + 1)).isEmpty()) {
            throw new IllegalStateException("Move below the staging area before capturing");
        }

        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            if (!world.getBlockState(pos).isAir()) {
                throw new IllegalStateException("Not enough empty sky here; try over low terrain or an ocean");
            }
        }

        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        try {
            // Thick ground supports rooted generators; the preview excludes the artificial platform.
            for (BlockPos pos : BlockPos.betweenClosed(low, origin.offset(radius, -1, radius))) {
                BlockState ground = Blocks.DIRT.defaultBlockState();
                if (pos.getY() == origin.getY() - 1) {
                    ground = Blocks.GRASS_BLOCK.defaultBlockState();
                    if (tree == TreeType.SOCOTRA) {
                        ground = Blocks.MYCELIUM.defaultBlockState();
                    }
                }

                world.setBlock(pos, ground, 18);
            }

            TreeNursery.prepareHabitat(world, origin, tree);
            TreeType.Result result = tree.generateBrush(world, origin, variant, height, new Random(seed));
            if (!result.success()) {
                throw new IllegalStateException(result.reason());
            }

            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, 0, -radius), high)) {
                BlockState state = world.getBlockState(pos);
                if (!state.isAir()) {
                    blocks.put(pos.subtract(origin).immutable(), state);
                }
            }
        }
        finally {
            // The entire volume was air before this synchronous attempt; no world tick intervenes.
            for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
                if (!world.getBlockState(pos).isAir()) {
                    world.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
                }
            }
        }

        if (blocks.isEmpty()) {
            throw new IllegalStateException("The generator produced no visible blocks");
        }

        return new Snapshot(tree, blocks, System.nanoTime() - started);
    }

    private TreeSpecimenCapture() {

    }
}
