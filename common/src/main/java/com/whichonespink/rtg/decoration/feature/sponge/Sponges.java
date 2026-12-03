package com.whichonespink.rtg.decoration.feature.sponge;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Plans rounded wet-sponge clusters on submerged ground.
 *
 * <p>Patch size controls a radius capped at three blocks. Only water positions enter the initial plan,
 * and a connectivity pass keeps the face-connected component containing the bed anchor, removing
 * detached fragments.
 *
 * <p>Optional absorption adds bounded water-removal writes to the plan, searching up to six breadth-first
 * steps and removing at most 64 water blocks. It checks safe access and biome membership instead of
 * invoking native sponge absorption. PlannedPatchPlacement validates the combined footprint before writing.
 */
public final class Sponges {

    public static final String ID = "rtg:sponges";
    public static final String NAME = "Sponges";

    public static List<String> materials() {

        return PatchMaterials.vanilla("wet_sponge");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, true, Sponges::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        var settings = brush.settings(PatchSettings.class).options().sponge();
        int depth = PlacementSupport.waterDepth(world, position);
        if (depth < settings.minDepth() || depth > settings.maxDepth()) {
            return false;
        }

        int radius = Math.clamp(size, 1, 3);
        state = Blocks.WET_SPONGE.defaultBlockState();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = 0; dy <= radius; dy++) {
                    if (dx * dx + dy * dy + dz * dz <= radius * radius) {
                        var q = position.offset(dx, dy, dz);
                        if (!DecorationWorldAccess.safe(world, q) || !BrushPlacementRules.sameBiome(world, q, biome)) {
                            return false;
                        }

                        if (world.getBlockState(q).is(Blocks.WATER)) {
                            plan.put(q, state);
                        }
                    }
                }
            }
        }

        // Keep only the face-connected component anchored on the bed, without detached fragments.
        var connected = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        if (plan.containsKey(position)) {
            connected.add(position);
            queue.add(position);
        }

        while (!queue.isEmpty()) {
            var q = queue.remove();
            for (var direction : Direction.values()) {
                var next = q.relative(direction);
                if (plan.containsKey(next) && connected.add(next)) {
                    queue.add(next);
                }
            }
        }

        plan.keySet().retainAll(connected);
        if (settings.absorb() && !plan.isEmpty()) {

            // Native absorption can query beyond the stage window. Plan a bounded equivalent instead.
            var visited = new HashSet<>(plan.keySet());
            var frontier = new ArrayDeque<>(plan.keySet());
            int removed = 0;
            for (int step = 0; step < 6 && !frontier.isEmpty() && removed < 64; step++) {
                int count = frontier.size();
                for (int i = 0; i < count && removed < 64; i++) {
                    var q = frontier.remove();
                    for (var d : Direction.values()) {
                        var next = q.relative(d);
                        if (removed >= 64 || !visited.add(next) || !DecorationWorldAccess.safe(world, next)
                            || !BrushPlacementRules.sameBiome(world, next, biome)) {
                            continue;
                        }

                        if (world.getBlockState(next).is(Blocks.WATER)) {
                            plan.put(next, Blocks.AIR.defaultBlockState());
                            frontier.add(next);
                            removed++;
                        }
                    }
                }
            }
        }

        return !connected.isEmpty();
    }
}
