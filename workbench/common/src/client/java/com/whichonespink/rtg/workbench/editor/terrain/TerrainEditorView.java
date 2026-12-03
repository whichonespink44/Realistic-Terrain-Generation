package com.whichonespink.rtg.workbench.editor.terrain;

import java.util.function.Consumer;

import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;

/**
 * Supplies terrain controls with the screen's searchable block-selection input.
 */
public interface TerrainEditorView extends WorkbenchEditorView {

    void search(String value, String hint, Consumer<String> change);
}
