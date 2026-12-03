package com.whichonespink.rtg.decoration.feature.azalea;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.definition.MarkerDefinitions;

/**
 * Places a small ground marker where the native azalea root system would have placed its tree.
 * MarkerDefinitions supplies the block, size and search bounds. Candidates must be writable, dry ground
 * in the azalea root patch tag, and the marker block must survive at each position.
 *
 * <p>The centre must be placed before neighbouring columns are tried. Writes aren't staged or rolled
 * back, and success means the centre was placed, even if surrounding terrain prevents the patch from
 * reaching its requested size. AzaleaRootSystemMixin keeps buried roots regardless of marker success.
 */
public final class AzaleaRootPatch {

    private static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, Rtg.id("azalea_root_patch_ground"));

    private AzaleaRootPatch() {

    }

    public static boolean place(WorldGenLevel level, BlockPos center, RandomSource random) {

        var settings = MarkerDefinitions.forLevel(level).azalea();
        var patch = new Patch(level, center, settings);
        if (!patch.paint(center)) {
            return false;
        }

        Direction first = Direction.from2DDataValue(random.nextInt(4));
        Direction side = random.nextBoolean() ? first.getClockWise() : first.getCounterClockWise();
        int target = settings.minimumBlocks() + random.nextInt(settings.maximumBlocks() - settings.minimumBlocks() + 1);
        if (patch.placed.size() < target) {
            BlockPos firstNeighbor = patch.neighbor(center, first);
            if (firstNeighbor != null && patch.placed.size() < target) {
                patch.neighbor(firstNeighbor, side);
            }
        }

        for (Direction edge : new Direction[]{side, first.getOpposite(), side.getOpposite()}) {
            if (patch.placed.size() >= target) {
                break;
            }

            patch.neighbor(center, edge);
        }

        // Keep the original small-patch layout and random consumption for the bundled settings.
        if (settings.maximumBlocks() > 5 || settings.radius() > 2) {
            for (int radius = 1; radius <= settings.radius() && patch.placed.size() < target; radius++) {
                for (int x = -radius; x <= radius && patch.placed.size() < target; x++) {
                    for (int z = -radius; z <= radius && patch.placed.size() < target; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) == radius) {
                            patch.column(center.offset(x, 0, z));
                        }
                    }
                }
            }
        }

        return true;
    }

    private static final class Patch {

        private final WorldGenLevel level;
        private final BlockPos center;
        private final MarkerDefinitions.Marker settings;
        private final Set<BlockPos> placed = new HashSet<>();

        private Patch(WorldGenLevel level, BlockPos center, MarkerDefinitions.Marker settings) {

            this.level = level;
            this.center = center;
            this.settings = settings;
        }

        private BlockPos neighbor(BlockPos from, Direction edge) {

            return column(from.relative(edge));
        }

        private BlockPos column(BlockPos next) {

            for (int dy = settings.heightTolerance(); dy >= -settings.heightTolerance(); dy--) {
                BlockPos ground = next.offset(0, dy, 0);
                if (paint(ground)) {
                    return ground;
                }
            }

            return null;
        }

        private boolean paint(BlockPos pos) {

            if (Math.abs(pos.getX() - center.getX()) > settings.radius()
                || Math.abs(pos.getZ() - center.getZ()) > settings.radius() || placed.contains(pos)
                || !level.ensureCanWrite(pos) || !level.getBlockState(pos).is(GROUND)
                || !level.getFluidState(pos).isEmpty() || !settings.block().canSurvive(level, pos)
                || settings.block().getBlock() instanceof FallingBlock
                && !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                return false;
            }

            if (!level.setBlock(pos, settings.block(), Block.UPDATE_CLIENTS)) {
                return false;
            }

            placed.add(pos.immutable());
            return true;
        }
    }
}
