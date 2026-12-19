package com.whichonespink.rtg.workbench.editor;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Provides the controls and navigation actions shared by Workbench section editors.
 *
 * <p>WorkbenchScreen implements the widget and layout details. Editors supply values and edit
 * callbacks through this interface, keeping control construction separate from screen lifecycle.</p>
 */
public interface WorkbenchEditorView {

    void heading(String text);

    default boolean group(String title, String summary) {

        heading(title);
        return true;
    }

    default void filter(String value, String hint, Consumer<String> change) {

    }

    void note(String text);

    void row(String title, Runnable action);

    void number(String label, double value, double min, double max, String help, DoubleConsumer change,
                DoubleFunction<String> format, Runnable reset);

    void remember();

    void rebuildEditor();

    void select(WorkbenchSection section);

    void openTerrainPreview();

    void openPregeneration();

    void worldBiomeSelected(String id);
}
