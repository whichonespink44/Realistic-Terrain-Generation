package com.whichonespink.rtg.decoration.feature.tree.species.rhizophora;

import java.util.ArrayList;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Raised stems with grounded prop roots and either upright or spreading crowns.
 */
public final class TreeMangrove extends TreeGenerator {

    private final boolean spreading;

    private TreeMangrove(boolean spreading) {

        this.spreading = spreading;
    }

    public static TreeMangrove thicket() {

        return new TreeMangrove(false);
    }

    public static TreeMangrove spreading() {

        return new TreeMangrove(true);
    }

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        if (!isGroundValid(world, origin) || !TreeWorldAccess.replaceable(world.getBlockState(origin))) {
            return false;
        }

        int height = trunkSize + crownSize;
        int rootHeight = Math.clamp(trunkSize, 2, spreading ? 4 : 5);
        int reach = spreading ? Math.clamp(height / 2, 4, 7) : Math.clamp(height / 3, 3, 5);
        double rotation = random.nextDouble() * Math.PI * 2;
        var feet = new ArrayList<BlockPos>();
        int count = spreading ? 5 : 4;
        for (int i = 0; i < count; i++) {
            double angle = rotation + i * Math.PI * 2 / count + (random.nextDouble() - .5) * .4;
            int radius = 2 + random.nextInt(spreading ? 4 : 3);
            BlockPos foot = origin.offset((int) Math.round(Math.cos(angle) * radius), 0,
                (int) Math.round(Math.sin(angle) * radius));
            for (int depth = 0; depth <= 3; depth++) {
                BlockPos candidate = foot.below(depth);
                if (world.acceptsGround(world.getBlockState(candidate.below()))) {
                    feet.add(candidate);
                    break;
                }
            }
        }

        if (feet.size() < 3) {
            return false;
        }

        BlockPos base = origin.above(rootHeight);
        for (BlockPos foot : feet) {
            BlockPos knee = new BlockPos(foot.getX(), origin.getY() + 1, foot.getZ());
            limb(world, base, knee, true);
            limb(world, knee, foot, true);
        }

        int fork = Math.max(rootHeight + 1, height / 2);
        BlockPos split = origin.above(fork);
        limb(world, base, split, false);
        for (int i = 0; i < count; i++) {
            double angle = rotation + i * Math.PI * 2 / count + (random.nextDouble() - .5) * .5;
            int rise = height - 3 - random.nextInt(2);
            BlockPos elbow = origin.offset((int) Math.round(Math.cos(angle) * reach * .45),
                fork + Math.max(1, (rise - fork) / 2), (int) Math.round(Math.sin(angle) * reach * .45));
            BlockPos tip = origin.offset((int) Math.round(Math.cos(angle) * reach), rise,
                (int) Math.round(Math.sin(angle) * reach));
            limb(world, split, elbow, false);
            limb(world, elbow, tip, false);
            crown(world, tip, spreading ? 3 : 2 + random.nextInt(2), spreading ? 2 : 3);
        }

        BlockPos top = origin.above(height - 2);
        limb(world, split, top, false);
        crown(world, top, 2, 2);
        return true;
    }

    private void limb(TreeCanvas world, BlockPos start, BlockPos end, boolean root) {

        int dx = end.getX() - start.getX();
        int dy = end.getY() - start.getY();
        int dz = end.getZ() - start.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2 + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            BlockPos pos = start.offset((int) Math.round(dx * t), (int) Math.round(dy * t),
                (int) Math.round(dz * t)).below();
            if (root) {
                var original = world.originalBlockState(pos);
                var material = Blocks.MANGROVE_ROOTS.defaultBlockState();
                if (world.acceptsGround(original) || original.getFluidState().is(FluidTags.WATER)) {
                    material = Blocks.MUDDY_MANGROVE_ROOTS.defaultBlockState();
                }

                world.putRoot(pos, material);
            }
            else {
                world.put(pos, logBlock);
            }
        }
    }

    private void crown(TreeCanvas world, BlockPos centre, int radius, int depth) {

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -depth; y <= depth; y++) {
                    double distance = (x * x + z * z) / (double) (radius * radius)
                        + y * y / (double) (depth * depth);
                    BlockPos pos = centre.offset(x, y, z).below();
                    if (distance <= 1.05 && !world.getBlockState(pos).is(logBlock.getBlock())
                        && !world.getBlockState(pos).is(Blocks.MANGROVE_ROOTS)
                        && !world.getBlockState(pos).is(Blocks.MUDDY_MANGROVE_ROOTS)) {
                        world.put(pos, leavesBlock);
                    }
                }
            }
        }
    }
}
