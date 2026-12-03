package com.whichonespink.rtg.workbench.ui;

/**
 * Marks authoring screens that should hide the debug overlay while they're open.
 *
 * <p>WorkbenchDebugOverlayMixin checks this interface without changing the player's saved
 * F3 or chart preferences. It doesn't provide layout, input handling or screen navigation.</p>
 */
public interface WorkbenchPanel {

}
