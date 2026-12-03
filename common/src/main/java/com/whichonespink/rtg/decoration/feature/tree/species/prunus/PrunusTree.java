package com.whichonespink.rtg.decoration.feature.tree.species.prunus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Provides shared limb and foliage geometry for the four cherry generators.
 * Limbs step along individual axes so diagonal branches remain face-connected. Foliage tufts use an
 * ellipsoid with randomly thinned edges and respect the inherited no-leaves setting.
 *
 * <p>Subclasses choose the branch layout and check the ground before drawing into TreeCanvas.
 * TreeType supplies dimensions and materials, and the canvas handles validation and world writes.
 */
public abstract class PrunusTree extends TreeGenerator {

    protected static BlockPos point(BlockPos origin, double angle, double radius, double y) {

        return origin.offset((int) Math.round(Math.cos(angle) * radius), (int) Math.round(y), (int) Math.round(Math.sin(angle) * radius));
    }

    protected static BlockPos lerp(BlockPos position, BlockPos b, double t) {

        return new BlockPos((int) Math.round(position.getX() + (b.getX() - position.getX()) * t), (int) Math.round(position.getY() + (b.getY() - position.getY()) * t), (int) Math.round(position.getZ() + (b.getZ() - position.getZ()) * t));
    }

    /**
     * Step each axis individually so even diagonal limbs remain face-connected.
     */
    protected void limb(TreeCanvas canvas, BlockPos position, BlockPos b) {

        int steps = Math.max(Math.abs(position.getX() - b.getX()), Math.max(Math.abs(position.getY() - b.getY()), Math.abs(position.getZ() - b.getZ())));
        BlockPos p = position;
        canvas.put(p, logBlock);
        for (int i = 1; i <= steps; i++) {
            BlockPos next = lerp(position, b, i / (double) steps);
            while (p.getY() != next.getY()) {
                p = p.offset(0, Integer.signum(next.getY() - p.getY()), 0);
                canvas.put(p, branchBlock);
            }

            while (p.getX() != next.getX()) {
                p = p.offset(Integer.signum(next.getX() - p.getX()), 0, 0);
                canvas.put(p, branchBlock);
            }

            while (p.getZ() != next.getZ()) {
                p = p.offset(0, 0, Integer.signum(next.getZ() - p.getZ()));
                canvas.put(p, branchBlock);
            }
        }
    }

    protected void tuft(TreeCanvas canvas, BlockPos centre, int rx, int ry, int rz, Random random) {

        if (noLeaves) {
            return;
        }

        for (int x = -rx; x <= rx; x++) {
            for (int y = -ry; y <= ry; y++) {
                for (int z = -rz; z <= rz; z++) {
                    double distance = x * x / Math.pow(rx + .5, 2) + y * y / Math.pow(ry + .5, 2) + z * z / Math.pow(rz + .5, 2);
                    if (distance > 1.25) {
                        continue;
                    }

                    if (distance > .85 && random.nextDouble() < .18) {
                        continue;
                    }

                    canvas.put(centre.offset(x, y, z), leavesBlock);
                }
            }
        }
    }
}
