package com.whichonespink.rtg.decoration.feature.kopje;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.feature.mushroom.GiantMushrooms;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

public final class Kopjes {

    public static final String ID = "rtg:kopjes";

    public static Brush create() {

        return PatchBrushes.create(ID, "Kopje Outcrops", new PatchSettings(0, 1, 3, 5, 0, false,
            List.of(PatchMaterials.variant("andesite", 70), PatchMaterials.variant("stone", 30))), .08, .35);
    }

    public static List<String> materials() {

        return GiantMushrooms.materials();
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Kopjes::plan, Kopjes::selectedGround);
    }

    private static boolean selectedGround(WorldGenLevel world, BlockPos position, Brush brush, BlockState state) {

        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
            || !state.isCollisionShapeFullBlock(world, position)) {
            return false;
        }

        for (String id : brush.distribution().filters().ground()) {
            if (PlacementFilter.matches(state, id)) {
                return true;
            }
        }

        return false;
    }

    private static boolean natural(WorldGenLevel world, BlockPos position, Brush brush, BlockState state) {

        return DecorationGround.soil(state) || state.is(BlockTags.BASE_STONE_OVERWORLD)
            || state.is(Blocks.GRAVEL) || selectedGround(world, position, brush, state);
    }

    private static boolean plan(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                BlockState material, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (material.isAir() || material.hasBlockEntity() || !material.getFluidState().isEmpty()
            || !material.isCollisionShapeFullBlock(world, origin)) {
            return false;
        }

        int radius = Math.clamp(size, 2, 6);
        Map<BlockPos, Integer> columns = new LinkedHashMap<>();
        double rotation = random.nextDouble() * Math.PI * 2;
        for (int lobe = 0; lobe < 4; lobe++) {
            double angle = rotation + lobe * Math.PI * 2 / 3;
            int cx = 0;
            int cz = 0;
            int r = radius;
            int h = radius + 2;
            if (lobe > 0) {
                cx = (int) Math.round(Math.cos(angle) * radius);
                cz = (int) Math.round(Math.sin(angle) * radius);
                r = Math.max(2, radius - 1);
                h = Math.max(2, radius - 1 + random.nextInt(2));
            }

            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    double distance = (x * x + z * z) / (double) (r * r);
                    if (distance < 1) {
                        int top = Math.max(1, (int) Math.floor(h * Math.sqrt(1 - distance)));
                        BlockPos column = origin.offset(cx + x, 0, cz + z);
                        columns.merge(column, top, Math::max);
                    }
                }
            }
        }

        for (var entry : columns.entrySet()) {
            BlockPos column = entry.getKey();
            if (!DecorationWorldAccess.safe(world, column)) {
                return false;
            }

            int groundY = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, column.getX(), column.getZ()) - 1;
            if (Math.abs(groundY - (origin.getY() - 1)) > 3) {
                return false;
            }

            BlockPos ground = new BlockPos(column.getX(), groundY, column.getZ());
            if (!DecorationWorldAccess.safe(world, ground) || !natural(world, ground, brush, world.getBlockState(ground))) {
                return false;
            }

            int top = Math.max(groundY + 1, origin.getY() + entry.getValue());
            for (int y = groundY; y <= top; y++) {
                BlockPos p = new BlockPos(column.getX(), y, column.getZ());
                if (!DecorationWorldAccess.safe(world, p)) {
                    return false;
                }

                BlockState existing = world.getBlockState(p);
                if (!existing.getFluidState().isEmpty() || existing.hasBlockEntity()
                    || (y == groundY ? !natural(world, p, brush, existing) : !existing.isAir())) {
                    return false;
                }

                plan.put(p, material);
            }
        }

        return true;
    }

    private Kopjes() {

    }
}
