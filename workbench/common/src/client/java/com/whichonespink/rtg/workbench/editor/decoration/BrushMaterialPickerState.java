package com.whichonespink.rtg.workbench.editor.decoration;

/**
 * Holds the material search text and add-variant state shared by brush-family editors.
 *
 * <p>This is temporary navigation state, not part of a saved brush. Family-specific selections,
 * such as an iceberg material slot, remain with the editor that understands them.</p>
 */
final class BrushMaterialPickerState {

    boolean addingVariant;
    String search = "";
}
