package com.whichonespink.rtg.config.ui;

/**
 * Marks screens that belong to the config editing flow.
 *
 * <p>ConfigDebugOverlayMixin hides debug text and charts while one of these screens is open without changing
 * the player's debug preferences. ColourPreview also uses this marker to distinguish returning to the editor
 * from leaving the config flow.
 */
public interface ConfigPanel {

}
