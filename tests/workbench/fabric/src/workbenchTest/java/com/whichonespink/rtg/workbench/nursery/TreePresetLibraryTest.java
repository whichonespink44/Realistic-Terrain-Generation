package com.whichonespink.rtg.workbench.nursery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

public final class TreePresetLibraryTest {

    public static void run() throws Exception {

        var mushrooms = TreeCatalogue.entries("giant");
        boolean red = false;
        boolean brown = false;
        for (var entry : mushrooms) {
            red |= entry.tree() == TreeType.GIANT_RED_MUSHROOM;
            brown |= entry.tree() == TreeType.GIANT_BROWN_MUSHROOM;
        }

        require(red && brown, "Both mushrooms must appear in the searchable nursery");
        require(TreeCatalogue.entries("").size() == TreeType.values().length,
            "Every registered tree must appear in the nursery");
        for (var type : List.of(TreeType.GIANT_RED_MUSHROOM, TreeType.GIANT_BROWN_MUSHROOM)) {
            var nursery = NurserySettings.forTree(type, 42, 48);
            require(nursery.equals(RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(nursery), NurserySettings.class)),
                "Mushroom nursery settings must round trip");
            var model = new TreeDetailModel(TreeBrushSettings.Variant.defaults(type));
            require(model.minimum(TreeDetailModel.Control.MIN_SIZE) == 3
                && model.maximum(TreeDetailModel.Control.MAX_SIZE) == 16
                && !model.controls().contains(TreeDetailModel.Control.TRUNK), "Mushroom controls must fit the shape");
            model.change(TreeDetailModel.Control.MIN_SIZE, 3);
            model.change(TreeDetailModel.Control.MAX_SIZE, 16);
        }

        var snags = TreeCatalogue.entries("broken snag");
        require(snags.size() == 1 && snags.getFirst().tree() == TreeType.BETULA_PENDULA_SNAG,
            "Broken snag is missing from the searchable nursery");
        require(!TreeBrushSettings.Variant.defaults(TreeType.BETULA_PENDULA_SNAG).leaves(true).leaves(),
            "Snag settings must remain leafless");
        require(!NurserySettings.forTree(TreeType.BETULA_PENDULA_SNAG, 0, 48).leavesEnabled(),
            "Nursery snag defaults must be leafless");
        var pineSnags = TreeCatalogue.entries("broken pine snag");
        require(pineSnags.size() == 1 && pineSnags.getFirst().tree() == TreeType.PINUS_PONDEROSA_SNAG,
            "Pine snag is missing from the searchable nursery");
        require(!TreeBrushSettings.Variant.defaults(TreeType.PINUS_PONDEROSA_SNAG).leaves(true).leaves(),
            "Pine snag settings must remain leafless");
        require(!NurserySettings.forTree(TreeType.PINUS_PONDEROSA_SNAG, 0, 48).leavesEnabled(),
            "Nursery pine snag defaults must be leafless");
        Path parent = Path.of("build", "tree-preset-tests");
        Files.createDirectories(parent);
        Path directory = Files.createTempDirectory(parent, "library-");
        var library = new TreePresetLibrary(directory);
        var settings = TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR)
            .minHeight(15).maxHeight(22).trunkShare(.6).weight(17)
            .materials("minecraft:birch_log", "minecraft:oak_leaves");
        var saved = library.create("Tall oak", settings, 123456L);
        var loaded = library.entries().getFirst().preset();
        require(saved.equals(loaded), "Complete settings/seed round trip");
        require(loaded.variant().weight() == 50, "Preset must not store brush weight");
        var recipe = new TreeBrushSettings(4, List.of(loaded.variant().weight(17)));
        var updated = library.update(saved, "Renamed oak", saved.variant().leaves(false), 77L);
        require(updated.id().equals(saved.id()), "Rename/update must retain stable ID");
        require(recipe.variants().getFirst().leaves() && recipe.variants().getFirst().weight() == 17,
            "Library update changed copied recipe");
        try {
            library.update(saved, "Stale edit", settings, 1L);
            throw new AssertionError("Stale update accepted");
        }
        catch (IOException expected) {
            require(library.entries().getFirst().preset().equals(updated), "Stale update damaged entry");
        }

        library.delete(updated);
        require(library.entries().isEmpty() && recipe.variants().getFirst().leaves(),
            "Delete changed copied recipe");
        var missing = library.create("Missing mod", settings.materials("missing_mod:wood", null), 9L);
        require(library.entries().getFirst().error() != null, "Missing material silently accepted");
        library.delete(missing);
        Files.writeString(directory.resolve("broken.json"), "{ broken");
        require(library.entries().getFirst().preset() == null, "Malformed file accepted");
        require(Files.readString(directory.resolve("broken.json")).equals("{ broken"), "Malformed file rewritten");
        var valid = library.create("Still works", settings, Long.MIN_VALUE);
        require(library.entries().size() == 2, "Malformed file hid healthy preset");
        var key = new TreeThumbnailCache.Key(settings, 1L);
        require(!key.equals(new TreeThumbnailCache.Key(settings.leaves(false), 1L)), "Settings ignored by cache");
        require(!key.equals(new TreeThumbnailCache.Key(settings, 2L)), "Seed ignored by cache");
        require(key.equals(new TreeThumbnailCache.Key(settings.weight(80), 1L)), "Weight fragmented preview cache");
        library.delete(valid);
        Files.delete(directory.resolve("broken.json"));
        Files.delete(directory);
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private TreePresetLibraryTest() {

    }
}
