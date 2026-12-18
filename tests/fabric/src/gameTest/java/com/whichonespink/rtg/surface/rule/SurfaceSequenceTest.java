package com.whichonespink.rtg.surface.rule;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules.SurfaceRule;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public final class SurfaceSequenceTest {

    @GameTest
    public void shortSequences(GameTestHelper test) {

        checkSequence(test, 2);
        checkSequence(test, 3);
        test.succeed();
    }

    @GameTest
    public void longerSequence(GameTestHelper test) {

        checkSequence(test, 4);
        test.succeed();
    }

    private static void checkSequence(GameTestHelper test, int length) {

        var results = List.of(Blocks.STONE.defaultBlockState(), Blocks.DIRT.defaultBlockState(),
            Blocks.SAND.defaultBlockState(), Blocks.GRAVEL.defaultBlockState());
        var calls = new ArrayList<Integer>();
        var rules = new ArrayList<SurfaceRule>();
        for (int i = 0; i < length; i++) {
            rules.add(new Probe(i, calls, results.get(i)));
        }

        var sequence = IndexedSurfaceSequence.prepare(rules);
        test.assertTrue((sequence instanceof IndexedSurfaceSequence) == (length > 3), "Sequence selection " + length);
        rules.clear();

        // Each height selects a different combination of matching rules on the same prepared sequence.
        int combinations = 1 << length;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < combinations; i++) {
                int mask = pass == 0 ? i : combinations - 1 - i;
                calls.clear();
                var actual = sequence.tryApply(-4, mask, 6);
                int first = Integer.numberOfTrailingZeros(mask);
                var expected = mask == 0 ? null : results.get(first);
                int count = mask == 0 ? length : first + 1;
                String context = "length " + length + ", mask " + mask;
                test.assertTrue(actual == expected, "First matching result for " + context);
                test.assertTrue(calls.size() == count, "Stopped at first match for " + context);
                for (int index = 0; index < count; index++) {
                    test.assertTrue(calls.get(index) == index, "Original rule order for " + context);
                }
            }
        }
    }

    private record Probe(int index, List<Integer> calls, BlockState result) implements SurfaceRule {

        @Override
        public BlockState tryApply(int x, int y, int z) {

            if (x != -4 || z != 6) {
                throw new AssertionError("Sequence changed the horizontal coordinates");
            }

            calls.add(index);
            return (y & (1 << index)) == 0 ? null : result;
        }
    }
}
