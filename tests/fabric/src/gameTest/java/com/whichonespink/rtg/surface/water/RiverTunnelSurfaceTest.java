package com.whichonespink.rtg.surface.water;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.helper.UndergroundRiverFaces;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;

/**
 * Checks the tunnel rock skin without changing water, deposits or unselected terrain.
 */
public final class RiverTunnelSurfaceTest {

    private static final class World implements InvocationHandler {

        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final List<BlockPos> writes = new ArrayList<>();
        private final WorldGenLevel level;

        private World() {

            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getSeed" -> 1234L;
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> true;
                case "getBlockState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState());
                case "setBlock" -> write((BlockPos) args[0], (BlockState) args[1]);
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }

        private boolean write(BlockPos pos, BlockState state) {

            writes.add(pos.immutable());
            blocks.put(pos.immutable(), state);
            return true;
        }
    }

    @GameTest
    public void rockSkin(GameTestHelper test) {

        World world = new World();
        List<UndergroundRiverFaces.Face> faces = new ArrayList<>();
        long seed = GenerationSeed.derive(1234, "river/tunnel-rock", 0, 0);
        for (int x = -16; x < 32; x++) {
            BlockPos support = new BlockPos(x, 75, 0);
            world.blocks.put(support, Blocks.GRANITE.defaultBlockState());
            faces.add(new UndergroundRiverFaces.Face(support, Direction.DOWN));
            faces.add(new UndergroundRiverFaces.Face(support, Direction.NORTH));
        }

        BlockState[] preserved = {
            Blocks.IRON_ORE.defaultBlockState(), Blocks.DRIPSTONE_BLOCK.defaultBlockState(),
            Blocks.MAGMA_BLOCK.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
            Blocks.WATER.defaultBlockState(), Blocks.CLAY.defaultBlockState()
        };
        for (int i = 0; i < preserved.length; i++) {
            BlockPos support = new BlockPos(i, 70, 0);
            world.blocks.put(support, preserved[i]);
            faces.add(new UndergroundRiverFaces.Face(support, Direction.NORTH));
        }

        BlockPos blocked = new BlockPos(0, 72, 4);
        world.blocks.put(blocked, Blocks.GRANITE.defaultBlockState());
        world.blocks.put(blocked.north(), Blocks.WATER.defaultBlockState());
        faces.add(new UndergroundRiverFaces.Face(blocked, Direction.NORTH));
        BlockPos unrelated = new BlockPos(0, 90, 0);
        world.blocks.put(unrelated, Blocks.GRANITE.defaultBlockState());
        RiverTunnelSurfacePainter.paint(world.level, faces);
        test.assertTrue(world.writes.size() == 48, "Each eligible support is painted once");
        for (int x = -16; x < 32; x++) {
            test.assertTrue(world.blocks.get(new BlockPos(x, 75, 0)).equals(
                    RiverTunnelSurfacePainter.material(seed, x, 75, 0)),
                "World coordinates determine the same material across chunk boundaries");
        }

        for (int i = 0; i < preserved.length; i++) {
            test.assertTrue(world.blocks.get(new BlockPos(i, 70, 0)).equals(preserved[i]),
                "Deposits, ores, water and masonry aren't replaced");
        }

        test.assertTrue(world.blocks.get(blocked).is(Blocks.GRANITE),
            "A stale candidate whose air is now water isn't painted");
        test.assertTrue(world.blocks.get(unrelated).is(Blocks.GRANITE), "Unselected terrain stays unchanged");
        RiverTunnelSurfacePainter.paint(world.level, faces);
        test.assertTrue(world.writes.size() == 48, "Repeating painting doesn't rewrite unchanged material");
        var custom = UndergroundRiverSettings.defaults();
        for (int i = 0; i < 3; i++) {
            custom = custom.withBlock(i, "minecraft:gold_block");
        }

        World customWorld = new World();
        BlockPos rock = new BlockPos(0, 75, 0);
        customWorld.blocks.put(rock, Blocks.STONE.defaultBlockState());
        var sample = List.of(new UndergroundRiverFaces.Face(rock, Direction.DOWN));
        RiverTunnelSurfacePainter.paint(customWorld.level, sample, custom.withEnabled(false));
        test.assertTrue(customWorld.writes.isEmpty(), "Disabled surface treatment is a no-op");
        RiverTunnelSurfacePainter.paint(customWorld.level, sample, custom);
        test.assertTrue(customWorld.blocks.get(rock).is(Blocks.GOLD_BLOCK), "Authored palette reaches painting");
        customWorld.blocks.put(rock, Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 3; i++) {
            custom = custom.withBlock(i, "minecraft:sand");
        }

        RiverTunnelSurfacePainter.paint(customWorld.level, sample, custom);
        test.assertTrue(customWorld.blocks.get(rock).is(Blocks.STONE), "Gravity materials cannot replace a roof");
        test.succeed();
    }
}
