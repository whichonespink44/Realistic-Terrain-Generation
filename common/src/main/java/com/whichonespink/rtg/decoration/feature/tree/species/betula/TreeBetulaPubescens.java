package com.whichonespink.rtg.decoration.feature.tree.species.betula;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RotatedPillarBlock;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeNoise;

/**
 * Builds slender birch geometry in upright, leaning and leafier forms.
 * A narrow stem carries short branches and small leaf tufts. Leaning forms shift the stem sideways
 * with connecting wood, while leafier forms add stem foliage and a taper below the crown.
 *
 * <p>BetulaPubescensSettings controls foliage amount, branch frequency, taper and lean separately from
 * the trunk and crown sizes supplied by TreeType. Leaf coverage uses a coordinate hash so changing
 * foliage amount doesn't consume additional geometry randomness.
 *
 * <p>Generation fills TreeCanvas after checking the ground. The caller remains responsible for
 * validating and committing the planned blocks.
 */
public final class TreeBetulaPubescens extends TreeGenerator {

    public enum Shape {SPIRE, LEANING, SPIRE_LEAFIER, LEANING_LEAFIER}

    private final Shape shape;
    private BetulaPubescensSettings settings = BetulaPubescensSettings.defaults();

    public void settings(BetulaPubescensSettings value) {

        settings = value;
    }

    public TreeBetulaPubescens(Shape shape) {

        this.shape = shape;
    }

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int crown = Math.min(height - 3, Math.max(height / 2, trunkSize));
        Direction lean = Direction.from2DDataValue(random.nextInt(4));
        BlockPos tip = origin;
        canvas.putRoot(origin.below(), logBlock);
        BlockPos[] stem = new BlockPos[height];
        int bend = height / 2 + random.nextInt(Math.max(1, height / 5));
        for (int y = 0; y < height; y++) {
            if ((shape == Shape.LEANING || shape == Shape.LEANING_LEAFIER) && leansAt(y, bend, height)) {

                // A horizontal connector makes the one-block shift face-connected.
                canvas.put(tip.above(), logBlock);
                tip = tip.relative(lean);
            }

            tip = new BlockPos(tip.getX(), origin.getY() + y, tip.getZ());
            stem[y] = tip;
            canvas.put(tip, logBlock);
        }

        int count = (int) Math.round(4 * settings.branchFrequency());
        int phase = random.nextInt(4);
        for (int i = 0; i < count; i++) {
            int y = crown + Math.min(height - crown - 2, i * Math.max(1, (height - crown - 1) / count));
            Direction dir = Direction.from2DDataValue((phase + i + (random.nextBoolean() ? 0 : 1)) % 4);
            int length = 1;
            BlockPos end = stem[y];
            for (int j = 0; j < length; j++) {
                end = end.relative(dir);
                var branch = branchBlock.hasProperty(RotatedPillarBlock.AXIS) ? branchBlock.setValue(RotatedPillarBlock.AXIS, dir.getAxis()) : branchBlock;
                canvas.put(end, branch);
            }

            tuft(canvas, end, random, true);
        }

        tuft(canvas, tip, random, true);

        // An optional short bare twig breaks up the long trunk silhouette.
        if (settings.branchFrequency() == 1 ? random.nextBoolean() : random.nextDouble() < settings.branchFrequency() * .5) {
            int y = Math.max(4, crown - 3 - random.nextInt(4));
            Direction dir = Direction.from2DDataValue(random.nextInt(4));
            var branch = branchBlock.hasProperty(RotatedPillarBlock.AXIS) ? branchBlock.setValue(RotatedPillarBlock.AXIS, dir.getAxis()) : branchBlock;
            canvas.put(stem[Math.min(y, height - 2)].relative(dir), branch);
        }

        if (!noLeaves && (shape == Shape.SPIRE_LEAFIER || shape == Shape.LEANING_LEAFIER)) {

            // Modest extra crown foliage, attached directly to the existing stem.
            for (int y = crown; y < height - 1; y += 2) {
                Direction side = Direction.from2DDataValue(random.nextInt(4));
                leaf(canvas, stem[y].relative(side));
                leaf(canvas, stem[y].relative(side).above());
            }

            // A broken fringe narrows from three leaves to one over the configured taper.
            // Keep a common side so this reads as a taper rather than a spiral.
            int side = random.nextInt(4);
            for (int down = 1; down <= settings.taperLength(); down++) {
                int y = crown - down;
                if (y < 4) {
                    break;
                }

                int countBelow = Math.max(1, (int) Math.ceil(3.0 * (settings.taperLength() - down + 1) / settings.taperLength()));
                for (int i = 0; i < countBelow; i++) {
                    leaf(canvas, stem[y].relative(Direction.from2DDataValue((side + i) % 4)));
                }
            }
        }

        return true;
    }

    private boolean leansAt(int y, int bend, int height) {

        if (settings.leanAmount() == 2) {
            return y == bend || y == height - 4;
        }

        for (int i = 0; i < settings.leanAmount(); i++) {
            if (y == bend + (int) Math.round(i * (height - 2.0 - bend) / Math.max(1, settings.leanAmount() - 1))) {
                return true;
            }
        }

        return false;
    }

    private void leaf(TreeCanvas canvas, BlockPos position) {

        double amount = settings.foliageAmount();

        // Independent spatial sample leaves the established geometry RNG sequence untouched.
        long hash = TreeNoise.hash(0x4249524348L, position.getX(), position.getZ()) ^ ((long) position.getY() * 0x9E3779B97F4A7C15L);
        double sample = (hash >>> 11) * 0x1.0p-53;
        if (amount < 1 && sample >= amount) {
            return;
        }

        canvas.put(position, leavesBlock);
        if (amount > 1 && sample < amount - 1) {
            canvas.put(position.above(), leavesBlock);
        }
    }

    private void tuft(TreeCanvas canvas, BlockPos log, Random random, boolean fuller) {

        if (noLeaves) {
            return;
        }

        leaf(canvas, log.above());
        int phase = random.nextInt(4);
        for (int i = 0; i < (fuller ? 3 : 1); i++) {
            Direction dir = Direction.from2DDataValue((phase + i) % 4);
            leaf(canvas, log.relative(dir));
            if (fuller && random.nextBoolean()) {
                leaf(canvas, log.relative(dir).above());
            }
        }

        if (fuller && random.nextBoolean()) {
            leaf(canvas, log.above(2));
        }
    }
}
