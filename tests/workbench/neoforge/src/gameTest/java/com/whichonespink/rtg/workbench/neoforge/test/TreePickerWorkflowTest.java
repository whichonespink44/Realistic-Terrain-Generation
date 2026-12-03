package com.whichonespink.rtg.workbench.neoforge.test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditor;
import com.whichonespink.rtg.workbench.nursery.TreeCatalogueScreen;
import com.whichonespink.rtg.workbench.nursery.TreeDetailModel;
import com.whichonespink.rtg.workbench.nursery.TreeDetailScreen;
import com.whichonespink.rtg.workbench.nursery.TreePresetLibrary;

final class TreePickerWorkflowTest {

    static void run(Minecraft client, WorkbenchScreen screen, WorkbenchEditingSession session) throws Exception {

        var original = session.draft();
        var brush = TreePlacement.create().withSettings(new TreeBrushSettings(4, List.of()));
        String biome = BiomeIds.canonical(screen.selectedBiome());
        try {
            session.edit(original.withDecorations(original.decorations().with(biome,
                BiomeRecipe.empty().brushes(List.of(brush)))));
            screen.select(WorkbenchSection.DECORATIONS);
            var editor = (RecipeEditor) field(screen, "recipeEditor").get(screen);
            edit(screen, editor, brush.id());
            press(screen, "Add tree variant");
            if (!(client.gui.screen() instanceof TreeCatalogueScreen)) {
                throw new AssertionError("Tree picker did not open");
            }

            press(client.gui.screen(), TreeNames.label(TreeType.QUERCUS_ROBUR));
            if (client.gui.screen() != screen || editor.brush().settings(TreeBrushSettings.class).variants().size() != 1
                || editor.brush().settings(TreeBrushSettings.class).variants().getFirst().generator() != TreeType.QUERCUS_ROBUR) {
                throw new AssertionError("Quick selection was lost when returning to Workbench");
            }

            edit(screen, editor, brush.id());
            press(screen, "Add tree variant");
            press(client.gui.screen(), "Inspect");
            if (!(client.gui.screen() instanceof TreeDetailScreen)) {
                throw new AssertionError("Inspector did not open");
            }

            var materialScreen = (TreeDetailScreen) client.gui.screen();
            var model = (TreeDetailModel) field(materialScreen, "model").get(materialScreen);
            press(materialScreen, "Palette: " + model.variant().palette());
            chooseMaterial(materialScreen, "minecraft:birch");
            press(materialScreen, "Wood: Palette default");
            chooseMaterial(materialScreen, "minecraft:oak_wood");
            press(materialScreen, "Leaves: Palette default");
            chooseMaterial(materialScreen, "minecraft:azalea_leaves");
            press(materialScreen, "Leaves: ON");
            var materialVariant = model.variant();
            if (!materialVariant.palette().equals("minecraft:birch")
                || !materialVariant.woodBlock().equals("minecraft:oak_wood")
                || !materialVariant.foliageBlock().equals("minecraft:azalea_leaves")
                || materialVariant.leaves()) {
                throw new AssertionError("Inspector material controls lost settings");
            }

            press(client.gui.screen(), "Use these settings");
            client.gui.screen().tick();
            if (client.gui.screen() != screen || editor.brush().settings(TreeBrushSettings.class).variants().size() != 2) {
                throw new AssertionError("Inspected settings were lost when returning to Workbench");
            }

            if (!editor.brush().settings(TreeBrushSettings.class).variants().getLast().equals(materialVariant)) {
                throw new AssertionError("Inspector materials were lost when applying to recipe");
            }

            var library = TreePresetLibrary.forGame(client.gameDirectory.toPath());
            var settings = TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR).minHeight(17).maxHeight(23);
            var preset = library.create("Fixture tall oak", settings, 42L);
            edit(screen, editor, brush.id());
            press(screen, "Add tree variant");
            var catalogue = (TreeCatalogueScreen) client.gui.screen();
            catalogue.setFilter(true);
            press(catalogue, "Fixture tall oak");
            var copied = editor.brush().settings(TreeBrushSettings.class).variants().getLast();
            if (!copied.equals(settings.weight(50)) || client.gui.screen() != screen) {
                throw new AssertionError("Saved preset quick selection lost settings");
            }

            edit(screen, editor, brush.id());
            press(screen, "Add tree variant");
            catalogue = (TreeCatalogueScreen) client.gui.screen();
            catalogue.setFilter(true);
            press(catalogue, "Inspect");
            var details = (TreeDetailScreen) client.gui.screen();
            for (var child : details.children()) {
                if (child instanceof EditBox box && box.getMessage().getString().equals("Preset name")) {
                    box.setValue("Fixture renamed oak");
                }
            }

            press(details, "Rename preset");
            preset = library.entries().getFirst().preset();
            if (!preset.name().equals("Fixture renamed oak") || !preset.variant().equals(settings.weight(50))) {
                throw new AssertionError("Rename changed saved settings");
            }

            press(details, "Delete preset");
            if (library.entries().size() != 1) {
                throw new AssertionError("Deletion skipped confirmation");
            }

            press(details, "Confirm delete preset");
            details.onClose();
            if (client.gui.screen() != catalogue || !(boolean) field(catalogue, "savedPresets").get(catalogue)
                || !library.entries().isEmpty()) {
                throw new AssertionError("Library return/filter/deletion failed");
            }

            catalogue.onClose();
            if (!editor.brush().settings(TreeBrushSettings.class).variants().getLast().equals(copied)) {
                throw new AssertionError("Library changes altered copied recipe");
            }

        }
        finally {
            session.edit(original);
            if (!session.save()) {
                throw new AssertionError("Could not restore fixture draft: " + session.error());
            }

            screen.select(WorkbenchSection.WORLD);
            client.gui.setScreen(screen);
        }
    }

    private static void chooseMaterial(TreeDetailScreen screen, String id) throws Exception {

        var choices = (Map<?, ?>) field(screen, "materialChoices").get(screen);
        for (var choice : choices.entrySet()) {
            if (id.equals(choice.getValue())) {
                ((Button) choice.getKey()).onPress(null);
                return;
            }
        }

        throw new AssertionError("Missing material choice: " + id);
    }

    private static void edit(WorkbenchScreen screen, RecipeEditor editor, String id) throws Exception {

        editor.resetNavigation();
        field(editor, "brushId").set(editor, id);
        field(editor, "editingBrush").setBoolean(editor, true);
        screen.rebuildEditor();
    }

    private static Field field(Object owner, String name) throws Exception {

        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void press(Screen screen, String label) {

        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                button.onPress(null);
                return;
            }
        }

        throw new AssertionError("Missing button: " + label);
    }

    private TreePickerWorkflowTest() {

    }
}
