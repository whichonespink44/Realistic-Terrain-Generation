package com.whichonespink.rtg.decoration.helper;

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
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;

/**
 * Checks bounded lighting placement, attachment survival and coverage of a dry tunnel shelf.
 */
public final class RiverTunnelLightingTest {

    private static final class World implements InvocationHandler {

        private final Map<BlockPos, BlockState> placed = new HashMap<>();
        private final WorldGenLevel level;
        private boolean flooded;
        private boolean partition;
        private int reads;

        private World() {

            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        private BlockState block(BlockPos pos) {

            reads++;
            if (placed.containsKey(pos)) {
                return placed.get(pos);
            }

            if (pos.getY() <= 62 || pos.getY() >= 78 || pos.getX() == -1 || partition && pos.getX() == 4) {
                return Blocks.STONE.defaultBlockState();
            }

            if (flooded && pos.getY() <= 64) {
                return Blocks.WATER.defaultBlockState();
            }

            return Blocks.AIR.defaultBlockState();
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getSeed" -> 1234L;
                case "getSeaLevel" -> 63;
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> true;
                case "getBlockState" -> block((BlockPos) args[0]);
                case "getFluidState" -> block((BlockPos) args[0]).getFluidState();
                case "setBlock" -> write((BlockPos) args[0], (BlockState) args[1]);
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }

        private boolean write(BlockPos pos, BlockState state) {

            if (!block(pos).isAir()) {
                throw new AssertionError("Lighting mustn't replace existing blocks");
            }

            placed.put(pos.immutable(), state);
            return true;
        }
    }

    @GameTest
    public void shelfLighting(GameTestHelper test) {

        List<UndergroundRiverFaces.Face> faces = new ArrayList<>();
        List<BlockPos> footing = new ArrayList<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                faces.add(new UndergroundRiverFaces.Face(new BlockPos(x, 78, z), Direction.DOWN));
                footing.add(new BlockPos(x, 63, z));
            }
        }

        for (int z = 0; z < 16; z++) {
            faces.add(new UndergroundRiverFaces.Face(new BlockPos(-1, 64, z), Direction.EAST));
        }

        World world = new World();
        RiverTunnelLighting.decorate(world.level, faces, footing);
        int lichen = 0;
        int tips = 0;
        for (var entry : world.placed.entrySet()) {
            BlockState state = entry.getValue();
            test.assertTrue(state.canSurvive(world.level, entry.getKey()), "Every attachment survives its support");
            if (state.is(Blocks.GLOW_LICHEN)) {
                lichen++;
                test.assertTrue(state.getLightEmission() == 7, "Lichen provides level 7 light");
            }
            else if (state.is(Blocks.CAVE_VINES)) {
                tips++;
                test.assertTrue(state.getValue(CaveVines.BERRIES) && state.getLightEmission() == 14,
                    "Every hanging tip bears luminous berries");
                test.assertTrue(state.getValue(GrowingPlantHeadBlock.AGE) == 25,
                    "Generated tips won't grow into the clearance");
                test.assertTrue(entry.getKey().getY() >= 67, "Vines retain clearance over water and footing");
            }
        }

        test.assertTrue(tips > 0 && tips <= 4, "An eight-block grid limits hanging vines");
        test.assertTrue(lichen > 0 && lichen <= 24, "Lichen supplements vines within its cap");
        int lit = 0;
        for (BlockPos feet : footing) {
            for (var light : world.placed.entrySet()) {
                if (feet.distManhattan(light.getKey()) < light.getValue().getLightEmission()) {
                    lit++;
                    break;
                }
            }
        }

        test.assertTrue(lit >= 230, "At least 90 percent of the unobstructed shelf receives estimated light");
        System.out.println("TUNNEL LIGHTING shelf=" + lit + "/256 lichen=" + lichen + " vines=" + tips
            + " reads=" + world.reads);
        World replay = new World();
        RiverTunnelLighting.decorate(replay.level, faces, footing);
        test.assertTrue(replay.placed.equals(world.placed), "Placement is deterministic without shared randomness");
        World flooded = new World();
        flooded.flooded = true;
        RiverTunnelLighting.decorate(flooded.level, faces, footing);
        for (BlockPos pos : flooded.placed.keySet()) {
            test.assertTrue(pos.getY() > 64, "Flooded stale footing isn't decorated");
        }

        World divided = new World();
        divided.partition = true;
        RiverTunnelLighting.decorate(divided.level, List.of(),
            List.of(new BlockPos(3, 63, 0), new BlockPos(5, 63, 0)));
        test.assertTrue(divided.placed.size() == 2,
            "Light across an opaque partition doesn't suppress a nearby source");
        RiverTunnelLighting.decorate(new World().level, List.of(), List.of());
        World off = new World();
        RiverTunnelLighting.decorate(off.level, faces, footing, UndergroundRiverSettings.defaults().withEnabled(false));
        test.assertTrue(off.placed.isEmpty() && off.reads == 0, "Disabled lighting is a no-op");
        RiverTunnelLighting.decorate(off.level, faces, footing,
            UndergroundRiverSettings.defaults().withLighting(0, 3, 8, 0));
        test.assertTrue(off.placed.isEmpty(), "Zero abundance and lichen budget place no lights");
        World shortVines = new World();
        RiverTunnelLighting.decorate(shortVines.level, faces, footing,
            UndergroundRiverSettings.defaults().withLighting(1, 2, 2, 0));
        test.assertTrue(shortVines.placed.size() == 8, "Four cells each place a two-block vine");
        test.succeed();
    }
}
