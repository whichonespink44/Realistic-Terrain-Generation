package com.whichonespink.rtg.decoration.helper;

import com.whichonespink.rtg.config.GenerationPolicies;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Checks face ownership, bounded cave intersections and dry support geometry without placing blocks.
 */
public final class UndergroundRiverFacesTest {

    private static final class Passage implements DensityFunction.SimpleFunction {

        private int calls;

        @Override
        public double compute(FunctionContext point) {

            calls++;
            if (point.blockX() >= -3 && point.blockX() <= 3 && point.blockY() < 75) {
                return -1;
            }

            return 1;
        }

        @Override
        public double minValue() {

            return -1;
        }

        @Override
        public double maxValue() {

            return 1;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException();
        }
    }

    private static final class World implements InvocationHandler {

        private final WorldGenLevel level;
        private boolean open;
        private boolean solid;
        private boolean floor;
        private int reads;

        private World() {

            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "getSeaLevel" -> 63;
                case "hasChunk" -> true;
                case "getBlockState" -> block((BlockPos) args[0]);
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }

        private BlockState block(BlockPos pos) {

            reads++;
            if (solid || floor && pos.getY() == 62) {
                return Blocks.STONE.defaultBlockState();
            }

            if (open || pos.getZ() == 5 || pos.getX() >= -3 && pos.getX() <= 3 && pos.getY() < 75) {
                return Blocks.AIR.defaultBlockState();
            }

            return Blocks.STONE.defaultBlockState();
        }
    }

    @GameTest
    public void boundedFaces(GameTestHelper test) {

        World world = new World();
        Passage passage = new Passage();
        var faces = UndergroundRiverFaces.find(world.level, BlockPos.ZERO, passage);
        test.assertTrue(passage.calls < 18 * 18 * 10, "Lazy density checks avoid sampling the entire volume");
        test.assertTrue(!faces.isEmpty(), "Covered passage has exposed faces");
        boolean ceiling = false;
        boolean wall = false;
        var unique = new HashSet<UndergroundRiverFaces.Face>();
        for (var face : faces) {
            test.assertTrue(unique.add(face), "Each oriented face appears once");
            test.assertTrue(face.support().getX() >= 0 && face.support().getX() < 16,
                "Support belongs to the central chunk");
            test.assertTrue(face.support().getZ() != 5 && face.air().getZ() != 5,
                "An intersecting cave remains open without recruiting uncovered cave walls");
            test.assertTrue(passage.compute(new DensityFunction.SinglePointContext(
                    face.air().getX(), face.air().getY(), face.air().getZ())) < 0,
                "Exposed air lies inside the passage");
            if (face.ceiling()) {
                ceiling = true;
                test.assertTrue(face.support().getY() == 75, "Ceilings face down into the tunnel");
            }
            else {
                wall = true;
                test.assertTrue(face.outward() == Direction.WEST && face.support().getX() == 4,
                    "Wall direction points from support into air");
            }
        }

        test.assertTrue(ceiling && wall, "Both kinds of face are available");
        test.assertTrue(world.reads == 18 * 18 * 20, "Block snapshot stays within its bounded halo");
        var negative = UndergroundRiverFaces.find(world.level, new BlockPos(-1, 0, 0), new Passage());
        for (var face : negative) {
            test.assertTrue(face.support().getX() < 0 && face.support().getX() >= -16,
                "Negative origins use floor division");
            test.assertTrue(!unique.contains(face), "Adjacent chunks don't duplicate supports");
        }

        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            var frame = new ChunkDecorationContext(RecipeBook.empty(), world.level, BlockPos.ZERO,
                GenerationPolicies.directorsCut());
            frame.riverFaces = faces;
            ChunkDecorationContext.CURRENT.set(frame);
            int reads = world.reads;
            test.assertTrue(UndergroundRiverFaces.get(world.level) == faces && world.reads == reads,
                "Consumers share the candidate list without further block reads");
            test.assertTrue(UndergroundRiverFaces.get(new World().level).isEmpty(),
                "Candidates cannot cross world contexts");
        }
        finally {
            ChunkDecorationContext.CURRENT.set(previous);
        }

        world.floor = true;
        var detected = UndergroundRiverFaces.detect(world.level, BlockPos.ZERO, new Passage());
        test.assertTrue(!detected.footing().isEmpty(), "The shared scan finds dry footing at water level");
        for (BlockPos feet : detected.footing()) {
            test.assertTrue(feet.getY() == 63 && feet.getZ() != 5,
                "Footing needs covered headroom and excludes open cave intersections");
        }

        world.floor = false;
        world.solid = true;
        Passage solidPassage = new Passage();
        test.assertTrue(UndergroundRiverFaces.find(world.level, BlockPos.ZERO, solidPassage).isEmpty(),
            "Solid terrain has no exposed faces");
        test.assertTrue(solidPassage.calls == 18 * 18, "Solid columns only sample the roof guard");
        world.solid = false;
        world.open = true;
        test.assertTrue(UndergroundRiverFaces.find(world.level, BlockPos.ZERO, new Passage()).isEmpty(),
            "Open channels don't produce tunnel faces");
        int before = world.reads;
        test.assertTrue(UndergroundRiverFaces.find(world.level, BlockPos.ZERO,
                DensityFunctions.constant(1)).isEmpty() && world.reads == before,
            "Disabled passages perform no block reads");
        test.succeed();
    }
}
