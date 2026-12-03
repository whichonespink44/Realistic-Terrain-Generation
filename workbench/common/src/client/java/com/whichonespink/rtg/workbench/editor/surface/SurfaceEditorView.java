package com.whichonespink.rtg.workbench.editor.surface;

import java.util.function.Consumer;

import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Connects surface controls to screen navigation, block search and biome information.
 *
 * <p>WorkbenchScreen implements the widgets and reports whether a water treatment is preserved
 * by the loaded data. SurfaceEditor owns the editing rules and updates the shared draft.</p>
 */
public interface SurfaceEditorView extends WorkbenchEditorView {

    String selectedBiome();

    WorkbenchSection section();

    void search(String value, String hint, Consumer<String> change);

    // No live server means the policy explanation isn't available.
    Boolean waterPreserved(String key, boolean bed);
}
