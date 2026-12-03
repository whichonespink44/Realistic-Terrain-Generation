package com.whichonespink.rtg.compat.modmenu;

import com.whichonespink.rtg.config.ui.ConfigScreen;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Provides RTG's config screen through Mod Menu's optional entry point.
 *
 * <p>The factory delegates to ConfigScreen.create with Mod Menu's parent screen, using the same editor and
 * save flow as RTG's other entry points. This adapter doesn't load or save settings itself.
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {

        return ConfigScreen::create;
    }
}
