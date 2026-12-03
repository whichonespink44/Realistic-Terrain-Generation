package com.whichonespink.rtg.decoration.feature.tree.species.dracaena;

import java.util.LinkedHashSet;
import java.util.Random;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Builds the Socotra tree's broad fungal umbrella and repeatedly forked supporting branches.
 * The configured trunk and foliage materials can be mushroom and moss blocks, so their overwrite
 * protection is registered explicitly rather than relying on log and leaf tags.
 *
 * <p>The canopy covers embedded branch ends while leaving the lower supporting network visible.
 * Glow lichen is added over planned surfaces and around the base, even when the canopy is disabled.
 *
 * <p>The generator fills TreeCanvas without writing to the world. TreeType uses it for ordinary
 * buffered placement, while DracaenaCinnabariPlacement can replay a geometry-only plan across chunks.
 */
public final class TreeDracaenaCinnabari extends TreeGenerator {

    private final Set<BlockPos> surfaces = new LinkedHashSet<>();

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        surfaces.clear();
        int height = trunkSize + crownSize;
        double radius = height * .64;
        double phase = random.nextDouble() * Math.PI * 2;
        int fork = Math.min(height - 5, trunkSize);

        // Mushroom blocks aren't tagged logs, so they need explicit root and overwrite protection.
        canvas.protectTrunkMaterial(logBlock.getBlock(), leavesBlock.getBlock());
        for (int y = -1; y <= fork; y++) {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    boolean square = x >= 0 && z >= 0;
                    boolean cross = x * x + z * z <= 1;
                    if ((y < fork * .45 && square) || (y >= fork * .35 && cross)
                        || (y <= 1 && cross)) {
                        canvas.putRoot(origin.offset(x, y, z), logBlock);
                        surfaces.add(origin.offset(x, y, z));
                    }
                }
            }
        }

        int arms = Math.max(8, (int) Math.ceil(radius * .55)) + random.nextInt(2);
        for (int arm = 0; arm < arms; arm++) {
            double angle = phase + arm * Math.PI * 2 / arms + (random.nextDouble() - .5) * .16;
            BlockPos elbow = point(origin, angle, radius * .36, fork + (height - fork) * .42);
            limb(canvas, origin.above(fork - 1), elbow);
            for (int side = -1; side <= 1; side += 2) {
                double splitAngle = angle + side * .22;
                BlockPos shoulder = point(origin, splitAngle, radius * .67, height - 5);
                limb(canvas, elbow, shoulder);
                int twigs = Math.max(3, height / 8);
                for (int twig = 0; twig < twigs; twig++) {
                    double tipAngle = splitAngle + (twig / (double) (twigs - 1) - .5) * .36;
                    BlockPos joint = point(origin, tipAngle, radius * .80, height - 6);
                    limb(canvas, shoulder, joint);
                    for (int end = -1; end <= 1; end += 2) {
                        BlockPos tip = point(origin, tipAngle + end * .045,
                            radius * (.86 + random.nextDouble() * .04), height - 5);
                        limb(canvas, joint, tip);
                    }
                }
            }
        }

        if (!noLeaves) {

            // Cover embedded branch ends while retaining the exposed supporting network below.
            canvas.protectTrunkMaterial(logBlock.getBlock(), null);
            canopy(canvas, origin, height, radius, phase);
            canvas.protectTrunkMaterial(logBlock.getBlock(), leavesBlock.getBlock());

        }

        surfaceLichen(canvas, random, origin, phase);
        baseLichen(canvas, random, origin);
        return true;
    }

    private void canopy(TreeCanvas canvas, BlockPos origin, int height, double radius, double phase) {

        int extent = (int) Math.ceil(radius * 1.08);
        BlockState paleMoss = Blocks.PALE_MOSS_BLOCK.defaultBlockState();
        BlockState foliage = leavesBlock;
        if (foliage.is(Blocks.FLOWERING_AZALEA_LEAVES)) {
            foliage = paleMoss;
        }

        for (int x = -extent; x <= extent; x++) {
            for (int z = -extent; z <= extent; z++) {
                double angle = Math.atan2(z, x);
                double rim = radius * (1 + .045 * Math.sin(angle * 5 + phase)
                    + .025 * Math.cos(angle * 9 - phase));
                double distance = Math.sqrt(x * x + z * z) / rim;
                if (distance > 1) {
                    continue;
                }

                int top = height + 1 - (int) Math.round(2.5 * distance * distance);
                int thickness = distance < .88 ? 5 : 4;
                double patch = Math.sin(x * .34 + phase) + Math.cos(z * .31 - phase)
                    + .45 * Math.sin((x + z) * .23);
                BlockState material = foliage;
                if (foliage.is(Blocks.MOSS_BLOCK) && patch > 1.25) {
                    material = paleMoss;
                }

                for (int y = top - thickness + 1; y <= top; y++) {
                    canvas.put(origin.offset(x, y, z), material);
                    surfaces.add(origin.offset(x, y, z));
                }
            }
        }
    }

    private void surfaceLichen(TreeCanvas canvas, Random random, BlockPos origin, double phase) {

        for (BlockPos support : surfaces) {
            int x = support.getX() - origin.getX();
            int y = support.getY() - origin.getY();
            int z = support.getZ() - origin.getZ();
            double patch = Math.sin(x * .29 + y * .37 + phase)
                + Math.cos(z * .33 - y * .21 - phase);
            double chance = .62 + .15 * patch;
            for (Direction direction : Direction.values()) {
                BlockPos target = support.relative(direction);
                if (canvas.safe(target) && random.nextDouble() < chance) {
                    lichen(canvas, target, direction.getOpposite());
                }
            }
        }
    }

    private void baseLichen(TreeCanvas canvas, Random random, BlockPos origin) {

        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                double distance = Math.sqrt(x * x + z * z);
                double chance = .85 * Math.max(0, 1 - distance / 8);
                if (random.nextDouble() >= chance) {
                    continue;
                }

                for (int y = 2; y >= -2; y--) {
                    BlockPos position = origin.offset(x, y, z);
                    BlockState below = canvas.getBlockState(position.below());
                    if (TreeWorldAccess.soil(below) || below.is(Blocks.MYCELIUM)) {
                        lichen(canvas, position, Direction.DOWN);
                        break;
                    }
                }
            }
        }

    }

    private static void lichen(TreeCanvas canvas, BlockPos position, Direction face) {

        BlockState state = canvas.getBlockState(position);
        if (state.isAir()) {
            state = Blocks.GLOW_LICHEN.defaultBlockState();
        }
        else if (!state.is(Blocks.GLOW_LICHEN)) {
            return;
        }

        canvas.put(position, state.setValue(MultifaceBlock.getFaceProperty(face), true));
    }

    private static BlockPos point(BlockPos origin, double angle, double radius, double y) {

        return origin.offset((int) Math.round(Math.cos(angle) * radius), (int) Math.round(y),
            (int) Math.round(Math.sin(angle) * radius));
    }

    private void limb(TreeCanvas canvas, BlockPos start, BlockPos end) {

        int steps = Math.max(Math.abs(end.getX() - start.getX()),
            Math.max(Math.abs(end.getY() - start.getY()), Math.abs(end.getZ() - start.getZ())));
        BlockPos position = start;
        canvas.put(position, branchBlock);
        surfaces.add(position);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            BlockPos next = new BlockPos((int) Math.round(start.getX() + (end.getX() - start.getX()) * t),
                (int) Math.round(start.getY() + (end.getY() - start.getY()) * t),
                (int) Math.round(start.getZ() + (end.getZ() - start.getZ()) * t));
            while (position.getY() != next.getY()) {
                position = position.offset(0, Integer.signum(next.getY() - position.getY()), 0);
                canvas.put(position, branchBlock);
                surfaces.add(position);
            }

            while (position.getX() != next.getX()) {
                position = position.offset(Integer.signum(next.getX() - position.getX()), 0, 0);
                canvas.put(position, branchBlock);
                surfaces.add(position);
            }

            while (position.getZ() != next.getZ()) {
                position = position.offset(0, 0, Integer.signum(next.getZ() - position.getZ()));
                canvas.put(position, branchBlock);
                surfaces.add(position);
            }
        }
    }
}
