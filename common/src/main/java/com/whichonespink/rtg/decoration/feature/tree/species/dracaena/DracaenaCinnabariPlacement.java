package com.whichonespink.rtg.decoration.feature.tree.species.dracaena;

import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Places large Socotra trees as matching pieces in each intersecting chunk.
 * BrushExecutor selects this path for a biome-targeted tree brush containing exactly one Socotra
 * variant. Candidate cells use seeds derived from the world, biome and brush ID, so each chunk
 * reconstructs the same anchor and geometry.
 *
 * <p>Anchor eligibility uses generated biome and base-height queries rather than neighbouring block
 * reads. Only the current chunk's blocks are inspected and written. Obstructed positions are skipped
 * individually, unlike TreeCanvas's whole-tree commit check.
 *
 * <p>Solid pieces are written before lichen. Lichen support across a chunk boundary comes from the
 * shared plan, while support inside the current chunk is checked against the blocks actually placed.
 */
public final class DracaenaCinnabariPlacement {

    private static final int CELL = 128;
    private static final int REACH = 40;

    public static int anchorReach() {

        return REACH;
    }

    public static boolean handles(Brush brush) {

        if (!brush.type().equals("rtg:trees") || brush.target() != BrushTarget.BIOME) {
            return false;
        }

        var variants = brush.settings(TreeBrushSettings.class).variants();
        return variants.size() == 1 && variants.getFirst().generator() == TreeType.SOCOTRA;
    }

    public static void place(WorldGenLevel world, BlockPos chunkOrigin, String biome, Brush brush) {

        var variant = brush.settings(TreeBrushSettings.class).variants().getFirst();
        if (variant.weight() <= 0 || brush.attempts() <= 0) {
            return;
        }

        var frame = ChunkDecorationContext.CURRENT.get();
        var regional = frame == null ? null : frame.regionalPlacement;
        int ox = Math.floorDiv(chunkOrigin.getX(), 16) * 16;
        int oz = Math.floorDiv(chunkOrigin.getZ(), 16) * 16;
        var generator = world.getLevel().getChunkSource().getGenerator();
        var noise = world.getLevel().getChunkSource().randomState();
        for (int gx = Math.floorDiv(ox - REACH, CELL); gx <= Math.floorDiv(ox + 15 + REACH, CELL); gx++) {
            for (int gz = Math.floorDiv(oz - REACH, CELL); gz <= Math.floorDiv(oz + 15 + REACH, CELL); gz++) {
                long seed = GenerationSeed.derive(world.getSeed(), biome + "/" + brush.id(), gx, gz);
                if (regional != null) {
                    seed = regional.seed("socotra-site", gx, gz);
                }

                Random random = new Random(seed);
                int x = gx * CELL + CELL / 2 + random.nextInt(49) - 24;
                int z = gz * CELL + CELL / 2 + random.nextInt(49) - 24;
                if (x + REACH < ox || x - REACH > ox + 15 || z + REACH < oz || z - REACH > oz + 15
                    || random.nextDouble() >= Math.min(1, brush.attempts() * 64)) {
                    continue;
                }

                if (regional != null && !regional.accepts(x, z, 0)) {
                    continue;
                }

                var anchorBiome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x),
                    QuartPos.fromBlock(world.getSeaLevel()), QuartPos.fromBlock(z), noise.sampler()).unwrapKey();
                if (anchorBiome.isEmpty() || !anchorBiome.get().identifier().toString().equals(biome)) {
                    continue;
                }

                double patch = (OpenSimplex2S.noise2(world.getSeed(), x / brush.patchScale(),
                    z / brush.patchScale()) + 1) * .5;
                if (random.nextDouble() > 1 - brush.patchStrength() + brush.patchStrength() * patch) {
                    continue;
                }

                int y = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, world, noise);
                int height = variant.minHeight() + random.nextInt(variant.maxHeight() - variant.minHeight() + 1);
                var filters = brush.distribution().filters();
                if (y < world.getSeaLevel() || y < filters.minY() || y > filters.maxY()
                    || y + height + 3 >= world.getMaxY()) {
                    continue;
                }

                boolean stable = true;
                for (int dx = 0; dx <= 1; dx++) {
                    for (int dz = 0; dz <= 1; dz++) {
                        int ground = generator.getBaseHeight(x + dx, z + dz,
                            Heightmap.Types.OCEAN_FLOOR_WG, world, noise);
                        if (Math.abs(ground - y) > 1) {
                            stable = false;
                        }
                    }
                }

                if (!stable) {
                    continue;
                }

                TreePalette palette;
                try {
                    palette = TreePalette.get(variant.palette()).materials(variant.woodBlock(), variant.foliageBlock());
                }
                catch (IllegalArgumentException ex) {
                    continue;
                }

                BlockPos anchor = new BlockPos(x, y, z);
                Map<BlockPos, BlockState> plan = plan(anchor, variant, height, palette, random);

                // Place solid support first. Lichen can face a neighbouring chunk's matching future piece.
                for (int pass = 0; pass < 2; pass++) {
                    for (var entry : plan.entrySet()) {
                        BlockPos position = entry.getKey();
                        BlockState block = entry.getValue();
                        boolean lichen = block.is(Blocks.GLOW_LICHEN);
                        if (position.getX() < ox || position.getX() > ox + 15 || position.getZ() < oz || position.getZ() > oz + 15
                            || lichen != (pass == 1)) {
                            continue;
                        }

                        BlockState old = world.getBlockState(position);
                        boolean root = position.getY() <= y && block.is(palette.log())
                            && TreeType.SOCOTRA.acceptsGround(old);
                        boolean mushroom = old.is(Blocks.MUSHROOM_STEM) || old.is(Blocks.BROWN_MUSHROOM_BLOCK)
                            || old.is(Blocks.RED_MUSHROOM_BLOCK);
                        if (root || TreeWorldAccess.replaceable(old) || mushroom) {
                            if (lichen) {
                                block = supportedLichen(world, position, block, ox, oz, plan);
                            }

                            if (block != null) {
                                world.setBlock(position, block, 2);
                            }
                        }
                    }
                }
            }
        }
    }

    private static BlockState supportedLichen(WorldGenLevel world, BlockPos position, BlockState block, int ox, int oz,
                                              Map<BlockPos, BlockState> plan) {

        boolean supported = false;
        for (Direction direction : Direction.values()) {
            var face = MultifaceBlock.getFaceProperty(direction);
            if (!block.getValue(face)) {
                continue;
            }

            BlockPos support = position.relative(direction);
            BlockState backing;
            if (support.getX() < ox || support.getX() > ox + 15 || support.getZ() < oz || support.getZ() > oz + 15) {
                backing = plan.getOrDefault(support, Blocks.AIR.defaultBlockState());
            }
            else {
                backing = world.getBlockState(support);
            }

            if (backing.isSolidRender()) {
                supported = true;
            }
            else {
                block = block.setValue(face, false);
            }
        }

        return supported ? block : null;
    }

    public static Map<BlockPos, BlockState> plan(BlockPos anchor, TreeBrushSettings.Variant variant, int height,
                                                 TreePalette palette, Random random) {

        var canvas = TreeCanvas.plan(anchor, TreeType.SOCOTRA.nurseryRadius(height, variant.trunkShare()));
        var tree = new TreeDracaenaCinnabari();
        int trunk = Math.max(4, (int) Math.round(height * variant.trunkShare()));
        tree.setTrunkSize(trunk);
        tree.setCrownSize(height - trunk);
        tree.setLogBlock(palette.log().defaultBlockState());
        tree.setBranchBlock(palette.log().defaultBlockState());
        tree.setLeavesBlock(palette.leaves());
        tree.setNoLeaves(!variant.leaves());
        tree.generate(canvas, random, anchor);
        return canvas.plannedBlocks();
    }
}
