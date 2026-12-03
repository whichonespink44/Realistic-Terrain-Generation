package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.List;
import java.util.function.Consumer;

import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;

/**
 * Supplies live feature information and controls to the inherited-decoration editors.
 *
 * <p>The screen reads the selected biome's registered features. DepositEditor and
 * InheritedDecorationEditor use this view to edit recipe limits and overrides without owning
 * registry access or widget layout.</p>
 */
public interface NativeDecorationEditorView extends WorkbenchEditorView {

    record Feature(String id, int stage, boolean ore) {

    }

    String selectedBiome();

    List<Feature> nativeFeatures();

    void depositHeight(boolean minimum, int value, Consumer<String> change);
}
