package com.whichonespink.rtg.generation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.generation.protection.BuriedPlacement;
import com.whichonespink.rtg.generation.protection.OutdoorExposure;

/**
 * Checks buried-placement scopes, original block snapshots and marker handling.
 *
 * <p>A supplied generation region provides block fixtures for eligibility, marker order and sulfur
 * fallbacks. Separate exposure fixtures check cached answers and cumulative search budgets.
 * Nested-scope checks verify that exceptions restore the previous placement context.</p>
 */
public final class BuriedPlacementTest {

    private static final BoundingBox BOUNDS = new BoundingBox(48, 190, 48, 63, 210, 63);
    private static final BlockPos ANCHOR = new BlockPos(54, 200, 54);

    public static void run(WorldGenRegion region) {

        try {
            exposureLifetime();
            scopesAndOriginals(region);
            eligibility(region);
            markerOrder(region);
            sulfurFallback(region);
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void exposureLifetime() {

        var blocks = new ExposureBlocks();
        var bounds = new BoundingBox(0, 0, 0, 0, 0, 0);
        var exposure = new OutdoorExposure(bounds, blocks);
        check(!exposure.exposed(BlockPos.ZERO), "Enclosed non-solid water is accepted");
        blocks.open = true;
        check(!exposure.exposed(BlockPos.ZERO), "Enclosed cache survives later queries");
        exposure = new OutdoorExposure(bounds, blocks);
        for (int i = 0; i < 8192; i++) {
            check(exposure.exposed(BlockPos.ZERO), "Open space reaches the envelope boundary");
        }

        blocks.open = false;
        check(exposure.exposed(BlockPos.ZERO), "Visit budget is cumulative across searches");
        check(!new OutdoorExposure(bounds, blocks).exposed(BlockPos.ZERO), "New instance has a fresh budget");
    }

    private static final class ExposureBlocks implements OutdoorExposure.Blocks {

        private boolean open;

        @Override
        public BlockState get(BlockPos pos) {

            if (pos.equals(BlockPos.ZERO) || open && pos.equals(new BlockPos(1, 0, 0))) {
                return Blocks.WATER.defaultBlockState();
            }

            return Blocks.STONE.defaultBlockState();
        }
    }

    private static void scopesAndOriginals(WorldGenRegion region) throws ReflectiveOperationException {

        reset(region);
        var outer = new BuriedPlacement(region, BOUNDS, false, false);
        try (outer) {
            try {
                try (var inner = new BuriedPlacement(region, BOUNDS, false, true)) {
                    check(BuriedPlacement.current() == inner, "Inner scope is active");
                    throw new IllegalStateException("fixture");
                }
            }
            catch (IllegalStateException expected) {
                check(BuriedPlacement.current() == outer, "Exception restores outer scope");
            }

            Method original = BuriedPlacement.class.getDeclaredMethod("original", BlockPos.class);
            original.setAccessible(true);
            BlockPos pos = ANCHOR.below(3);
            check(region.setBlock(pos, Blocks.BRICKS.defaultBlockState(), 2), "Buried write succeeds");
            check(((BlockState) original.invoke(outer, pos)).is(Blocks.STONE), "Original state survives write");
            check(((BlockState) original.invoke(outer, new BlockPos(46, 197, 54))).isAir(),
                "Unknown horizontal space is conservative air");
        }

        check(BuriedPlacement.current() == null, "Outer scope clears");
        try (var fresh = new BuriedPlacement(region, BOUNDS, false, false)) {
            Method original = BuriedPlacement.class.getDeclaredMethod("original", BlockPos.class);
            original.setAccessible(true);
            check(((BlockState) original.invoke(fresh, ANCHOR.below(3))).is(Blocks.BRICKS),
                "New scope does not reuse original block cache");
        }
    }

    private static void eligibility(WorldGenRegion region) {

        for (int mask = 0; mask < 8; mask++) {
            reset(region);
            boolean enabled = (mask & 1) != 0;
            boolean clipped = (mask & 2) != 0;
            boolean retained = (mask & 4) != 0;
            var scope = new BuriedPlacement(region, BOUNDS, enabled, false);
            try (scope) {
                if (clipped) {
                    region.setBlock(ANCHOR.above(), Blocks.BRICKS.defaultBlockState(), 2);
                }

                if (retained) {
                    region.setBlock(ANCHOR.below(3), Blocks.BRICKS.defaultBlockState(), 2);
                }
            }

            scope.finish();
            check(region.getBlockState(ANCHOR).is(Blocks.SUSPICIOUS_GRAVEL) == (mask == 7),
                "Marker requires enabled, clipped and retained");
        }
    }

    private static void markerOrder(WorldGenRegion region) throws ReflectiveOperationException {

        var source = (RtgBiomeSource) region.getLevel().getChunkSource().getGenerator().getBiomeSource();
        Field field = RtgBiomeSource.class.getDeclaredField("markers");
        field.setAccessible(true);
        var previous = (MarkerDefinitions.Settings) field.get(source);
        var defaults = MarkerDefinitions.defaults();
        field.set(source, new MarkerDefinitions.Settings(defaults.azalea(),
            new MarkerDefinitions.Marker(Blocks.SUSPICIOUS_GRAVEL.defaultBlockState(), 2, 5, 2, 0),
            defaults.sulfurSprings()));
        try {
            for (boolean reverse : new boolean[]{false, true}) {
                reset(region);
                var scope = new BuriedPlacement(region, BOUNDS, true, false);
                try (scope) {
                    var other = ANCHOR.offset(2, 1, 2);
                    region.setBlock(reverse ? ANCHOR.above() : other, Blocks.BRICKS.defaultBlockState(), 2);
                    region.setBlock(reverse ? other : ANCHOR.above(), Blocks.BRICKS.defaultBlockState(), 2);
                    region.setBlock(ANCHOR.below(3), Blocks.BRICKS.defaultBlockState(), 2);
                }

                scope.finish();
                int count = 2 + RandomSource.create(ANCHOR.asLong() ^ region.getSeed()).nextInt(4);
                List<BlockPos> candidates = List.of(ANCHOR, ANCHOR.offset(-1, 0, -1), ANCHOR.offset(-1, 0, 0),
                    ANCHOR.offset(-1, 0, 1), ANCHOR.offset(0, 0, -1));
                List<BlockPos> actual = new ArrayList<>();
                for (int x = 48; x <= 63; x++) {
                    for (int z = 48; z <= 63; z++) {
                        var pos = new BlockPos(x, 200, z);
                        if (region.getBlockState(pos).is(Blocks.SUSPICIOUS_GRAVEL)) {
                            actual.add(pos);
                        }
                    }
                }

                check(actual.size() == count && actual.containsAll(candidates.subList(0, count)),
                    "Packed anchor selection, seeded count and ring search remain deterministic");
            }
        }
        finally {
            field.set(source, previous);
        }
    }

    private static void sulfurFallback(WorldGenRegion region) {

        for (boolean blockAll : new boolean[]{false, true}) {
            reset(region);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    region.getLevel().setBlock(ANCHOR.offset(x, 0, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    region.getLevel().setBlock(ANCHOR.offset(x, 1, z), Blocks.SHORT_GRASS.defaultBlockState(), 2);
                }
            }

            BlockPos candidate = ANCHOR.offset(-2, 1, -2);
            if (!blockAll) {
                region.getLevel().setBlock(candidate, Blocks.AIR.defaultBlockState(), 2);
            }

            check(Blocks.SHORT_GRASS.defaultBlockState().canSurvive(region, ANCHOR.above()),
                "Vegetation fixture has valid support before marker placement");
            var scope = new BuriedPlacement(region, BOUNDS, true, true);
            try (scope) {
                region.setBlock(ANCHOR.above(), Blocks.SULFUR.defaultBlockState(), 2);
                region.setBlock(ANCHOR.below(3), Blocks.SULFUR.defaultBlockState(), 2);
            }

            scope.finish();
            check(region.getBlockState(ANCHOR.above()).is(Blocks.SHORT_GRASS), "Marker does not clear vegetation");
            int spikes = 0;
            for (int x = 48; x <= 63; x++) {
                for (int z = 48; z <= 63; z++) {
                    if (region.getBlockState(new BlockPos(x, 201, z)).is(Blocks.SULFUR_SPIKE)) {
                        spikes++;
                    }
                }
            }

            check(spikes == (blockAll ? 0 : 1), "Sulfur remains one spike within radius two");
            if (!blockAll) {
                check(region.getBlockState(candidate).is(Blocks.SULFUR_SPIKE), "First valid radius-two candidate wins");
            }
        }

        reset(region);
    }

    private static void reset(WorldGenRegion region) {

        for (int x = 47; x <= 64; x++) {
            for (int z = 47; z <= 64; z++) {
                for (int y = 194; y <= 203; y++) {
                    BlockState state = Blocks.AIR.defaultBlockState();
                    if (y <= 200) {
                        state = Blocks.STONE.defaultBlockState();
                    }

                    region.getLevel().setBlock(new BlockPos(x, y, z), state, 2);
                }
            }
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
