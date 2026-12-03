package com.whichonespink.rtg.workbench.neoforge.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.workbench.nursery.TreeNameAuthoring;
import com.whichonespink.rtg.workbench.nursery.TreeSpecimenCapture;
import com.whichonespink.rtg.workbench.nursery.TreeSpecimenImage;

final class TreeCaptureTest implements Supplier<List<TreeSpecimenCapture.Snapshot>> {

    private final IntegratedServer server;

    TreeCaptureTest(IntegratedServer server) {

        this.server = server;
    }

    @Override
    public List<TreeSpecimenCapture.Snapshot> get() {

        var level = server.overworld();
        BlockPos centre = new BlockPos(0, 64, 0);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                level.getChunk(x, z);
            }
        }

        List<TreeSpecimenCapture.Snapshot> snapshots = new ArrayList<>();
        for (TreeType tree : TreeType.values()) {
            var first = TreeSpecimenCapture.capture(level, centre, tree);
            var second = TreeSpecimenCapture.capture(level, centre, tree);
            if (!first.blocks().equals(second.blocks())) {
                throw new AssertionError("Non-repeatable specimen " + tree);
            }

            snapshots.add(first);
            System.out.println("TREE CAPTURE " + tree + " blocks=" + first.blocks().size() +
                " firstMs=" + first.elapsedNanos() / 1_000_000 + " repeatMs=" + second.elapsedNanos() / 1_000_000);
        }

        var variant = TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR).minHeight(20).maxHeight(20);
        var custom = TreeSpecimenCapture.capture(level, centre, variant, 20, 1234);
        var repeat = TreeSpecimenCapture.capture(level, centre, variant, 20, 1234);
        var changedSeed = TreeSpecimenCapture.capture(level, centre, variant, 20, 5678);
        if (!custom.blocks().equals(repeat.blocks()) || custom.blocks().equals(changedSeed.blocks())) {
            throw new AssertionError("Custom specimen seed/variant is not honoured");
        }

        var bareTree = TreeBrushSettings.Variant.defaults(TreeType.PINUS_PONDEROSA).leaves(false);
        long magmaSeed = 22048860256162393L;
        var wooden = TreeSpecimenCapture.capture(level, centre, bareTree, 28, magmaSeed);
        var magma = TreeSpecimenCapture.capture(level, centre,
            bareTree.materials("minecraft:magma_block", null), 28, magmaSeed);
        if (!wooden.blocks().keySet().equals(magma.blocks().keySet())) {
            throw new AssertionError("Magma override changed leafless ponderosa geometry");
        }

        for (var state : magma.blocks().values()) {
            if (!state.is(Blocks.MAGMA_BLOCK)) {
                throw new AssertionError("Magma specimen retained a different material");
            }
        }

        var stripped = TreeSpecimenCapture.capture(level, centre,
            bareTree.materials("minecraft:stripped_birch_log", null), 28, magmaSeed);
        if (!wooden.blocks().keySet().equals(stripped.blocks().keySet())) {
            throw new AssertionError("Stripped pair changed tree geometry");
        }

        boolean hasLog = false;
        boolean hasWood = false;
        for (var state : stripped.blocks().values()) {
            hasLog |= state.is(Blocks.STRIPPED_BIRCH_LOG);
            hasWood |= state.is(Blocks.STRIPPED_BIRCH_WOOD);
            if (!state.is(Blocks.STRIPPED_BIRCH_LOG) && !state.is(Blocks.STRIPPED_BIRCH_WOOD)) {
                throw new AssertionError("Stripped tree retained an unexpected material");
            }
        }

        if (!hasLog || !hasWood) {
            throw new AssertionError("Stripped tree must retain logs and cover exposed base ends with wood");
        }

        var palette = TreePalette.get("minecraft:oak");
        var allBark = palette.materials("minecraft:stripped_birch_wood", null);
        var nether = palette.materials("minecraft:stripped_crimson_stem", null);
        if (allBark.log() != Blocks.STRIPPED_BIRCH_WOOD || allBark.wood() != Blocks.STRIPPED_BIRCH_WOOD
            || nether.log() != Blocks.STRIPPED_CRIMSON_STEM || nether.wood() != Blocks.STRIPPED_CRIMSON_HYPHAE) {
            throw new AssertionError("Explicit bark override or stripped Nether pair resolved incorrectly");
        }

        System.out.println("STRIPPED TREE PASS: unchanged geometry, paired log and bark materials");

        System.out.println("MAGMA TREE PASS: " + magma.blocks().size() + " blocks, same geometry as wooden tree");

        for (TreeType tree : List.of(TreeType.PINUS_PONDEROSA, TreeType.PICEA_SITCHENSIS, TreeType.PICEA_PUNGENS)) {
            var icy = TreeBrushSettings.Variant.defaults(tree).palette("rtg:ice_tree");
            var ice = TreeSpecimenCapture.capture(level, centre, icy, (icy.minHeight() + icy.maxHeight()) / 2, 1234);
            boolean trunk = false;
            boolean crown = false;
            for (var state : ice.blocks().values()) {
                trunk |= state.is(Blocks.PACKED_ICE);
                crown |= state.is(Blocks.ICE);
                if (!state.is(Blocks.PACKED_ICE) && !state.is(Blocks.ICE)) {
                    throw new AssertionError("Ice palette left ordinary materials: " + tree);
                }
            }

            if (!trunk || !crown || !tree.acceptsGround(Blocks.SNOW_BLOCK.defaultBlockState())) {
                throw new AssertionError("Ice palette or unchanged snow restriction failed: " + tree);
            }
        }

        System.out.println("NORMAL TREE ICE PALETTES PASS: three normal generators, ground restrictions unchanged");

        BlockPos sentinel = new BlockPos(0, level.getMaxY() - 83, 0);
        level.setBlock(sentinel, Blocks.STONE.defaultBlockState(), 18);
        try {
            try {
                TreeSpecimenCapture.capture(level, centre, TreeType.QUERCUS_ROBUR);
                throw new AssertionError("Occupied staging area accepted");
            }
            catch (IllegalStateException expected) {
                if (!level.getBlockState(sentinel).is(Blocks.STONE)) {
                    throw new AssertionError("Existing staging block modified");
                }
            }
        }
        finally {
            level.setBlock(sentinel, Blocks.AIR.defaultBlockState(), 18);
        }

        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(-48, level.getMaxY() - 96, -48),
            new BlockPos(48, level.getMaxY() - 2, 48))) {
            if (!level.getBlockState(pos).isAir()) {
                throw new AssertionError("Staging block remains at " + pos);
            }
        }

        return snapshots;
    }

    static void render(Minecraft client, List<TreeSpecimenCapture.Snapshot> snapshots) throws Exception {

        Path directory = Path.of(System.getProperty("rtg.test.fixture"), "tree-previews");
        Files.createDirectories(directory);
        Path names = directory.resolve("tree-names-test.json");
        Files.writeString(names, "{}");
        TreeNameAuthoring.write(names, TreeType.QUERCUS_ROBUR, new TreeNames.Names("Test oak", "Test friendly"));
        TreeNameAuthoring.write(names, TreeType.PINUS_MONTICOLA, new TreeNames.Names("Test pine", "Other"));
        String saved = Files.readString(names);
        if (!saved.contains("Test oak") || !saved.contains("Test pine")) {
            throw new AssertionError("Name saving discarded another authored entry");
        }

        var originalName = TreeNames.get(TreeType.QUERCUS_ROBUR);
        try {
            TreeNames.update(TreeType.QUERCUS_ROBUR, new TreeNames.Names("Test oak", "Test friendly"));
            if (!TreeNames.label(TreeType.QUERCUS_ROBUR).equals("Test oak / Test friendly")) {
                throw new AssertionError("Live authored names did not refresh");
            }
        }
        finally {
            TreeNames.update(TreeType.QUERCUS_ROBUR, originalName);
        }

        var prep = new TreeSpecimenImage.Preparation(snapshots.getFirst());
        while (!prep.step(client)) {
            // Finish model preparation on the client before exercising worker-safe projection.
        }

        var geometry = prep.finish();
        if (Arrays.equals(geometry.rasterise(256), geometry.rasterise(256, 1.8, .2, 1.5, .1, 0))) {
            throw new AssertionError("Camera controls did not change the rendered image");
        }

        for (var snapshot : snapshots) {
            long start = System.nanoTime();
            try (var image = TreeSpecimenImage.render(client, snapshot, 512)) {
                int changed = 0;
                for (int y = 0; y < 512; y++) {
                    for (int x = 0; x < 512; x++) {
                        if (image.getPixel(x, y) != 0xFF202720) {
                            changed++;
                        }
                    }
                }

                if (changed < 100) {
                    throw new AssertionError("Empty thumbnail " + snapshot.tree());
                }

                image.writeToFile(directory.resolve(snapshot.tree().name() + ".png"));
            }

            System.out.println("TREE RENDER " + snapshot.tree() + " ms=" + (System.nanoTime() - start) / 1_000_000);
        }
    }
}
