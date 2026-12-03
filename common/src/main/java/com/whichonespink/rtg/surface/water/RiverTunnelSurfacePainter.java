package com.whichonespink.rtg.surface.water;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverFaces;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Paints a one-block rock skin on detected dry river tunnel walls and ceilings.
 *
 * <p>World-coordinate patches continue across faces and chunk edges without consuming decoration
 * randomness. Only ordinary rock is replaced, preserving ores, cave deposits and the existing bed.
 * The shared candidates remain available for later attachments, which must recheck their supports.
 */
public final class RiverTunnelSurfacePainter {

    private RiverTunnelSurfacePainter() {

    }

    public static void paint(WorldGenLevel world) {

        var faces = UndergroundRiverFaces.get(world);
        if (!faces.isEmpty()) {
            paint(world, faces, UndergroundRiverSettings.applied(world));
        }
    }

    static void paint(WorldGenLevel world, List<UndergroundRiverFaces.Face> faces) {

        paint(world, faces, UndergroundRiverSettings.defaults());
    }

    static void paint(WorldGenLevel world, List<UndergroundRiverFaces.Face> faces, UndergroundRiverSettings settings) {

        if (!settings.enabled() || faces.isEmpty()) {
            return;
        }

        long seed = GenerationSeed.derive(world.getSeed(), "river/tunnel-rock", 0, 0);
        BlockState[] palette = new BlockState[3];
        var defaults = UndergroundRiverSettings.defaults().palette();
        for (int i = 0; i < palette.length; i++) {
            var id = Identifier.tryParse(settings.palette().get(i));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                id = Identifier.parse(defaults.get(i));
            }

            palette[i] = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        }

        BlockPos previous = null;
        for (var face : faces) {
            var support = face.support();
            if (support.equals(previous)) {
                continue;
            }

            var air = face.air();
            if (!DecorationWorldAccess.safe(world, support) || !DecorationWorldAccess.safe(world, air)) {
                continue;
            }

            BlockState current = world.getBlockState(support);
            if (!replaceable(current) || !world.getBlockState(air).isAir()
                || !current.isFaceSturdy(world, support, face.outward())) {
                continue;
            }

            previous = support;
            BlockState material = palette[materialIndex(seed, support.getX(), support.getY(), support.getZ())];
            if (material.getBlock() instanceof FallingBlock || material.hasBlockEntity()
                || !material.getFluidState().isEmpty() || !material.isFaceSturdy(world, support, face.outward())
                || !material.canSurvive(world, support)) {
                continue;
            }

            if (!current.equals(material)) {
                world.setBlock(support, material, 2);
            }
        }
    }

    static BlockState material(long seed, int x, int y, int z) {

        return switch (materialIndex(seed, x, y, z)) {
            case 1 -> Blocks.ANDESITE.defaultBlockState();
            case 2 -> Blocks.TUFF.defaultBlockState();
            default -> Blocks.STONE.defaultBlockState();
        };
    }

    private static int materialIndex(long seed, int x, int y, int z) {

        double patch = OpenSimplex2S.noise3_ImproveXZ(seed, x / 18.0, y / 12.0, z / 18.0);
        if (patch < -.22) {
            return 2;
        }

        if (patch > .18) {
            return 1;
        }

        return 0;
    }

    private static boolean replaceable(BlockState state) {

        return state.is(Blocks.STONE) || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
            || state.is(Blocks.GRANITE) || state.is(Blocks.TUFF);
    }
}
