package com.whichonespink.rtg.workbench.editor.colour;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Connects colour editing to the screen's biome selection, inputs and colour picker.
 *
 * <p>WorkbenchScreen supplies registry-backed native colours and widget behaviour. ColourEditor
 * uses those services to display and edit the shared colour draft.</p>
 */
public interface ColourEditorView extends WorkbenchEditorView {

    String selectedBiome();

    WorkbenchSection section();

    List<String> availableBiomeIds();

    int nativeWater(String biome);

    void colourLabel(String label, String effective);

    Supplier<String> colourInput(String label, String own, Consumer<String> change, Runnable inherit);

    void openColourPicker(String label, String initial, Consumer<String> accept);
}
