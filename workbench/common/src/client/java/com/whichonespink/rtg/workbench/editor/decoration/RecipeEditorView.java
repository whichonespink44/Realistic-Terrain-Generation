package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;

/**
 * Provides recipe navigation and input controls to the decoration editors.
 *
 * <p>The screen owns widgets, biome selection and scroll handling. RecipeEditor and its brush
 * editors use these callbacks to build controls without owning the screen lifecycle.</p>
 */
public interface RecipeEditorView extends WorkbenchEditorView {

    void surfaceTargets(List<RegionVariant> variants, String current, boolean regional, Consumer<String> select);

    void filter(String value, String hint, Consumer<String> change);

    void openTreeCatalogue(TreeBrushSettings.Variant selected, Predicate<TreeBrushSettings.Variant> choice,
                           Runnable cancel);

    String selectedBiome();

    default void inspectionLink(String label, Runnable action) {

        row(label, action);
    }

    default void inspect(boolean active) {

    }

    default void brushLink(String title, BooleanSupplier selected, Runnable action) {

    }

    void recipeAction(String title, boolean enabled, Runnable action);

    void resetRecipeScroll();

    void selectableRow(String title, String tooltip, BooleanSupplier selected, Runnable action);

    Supplier<String> textInput(String label, String value, int maxLength, String hint, Consumer<String> change);
}
