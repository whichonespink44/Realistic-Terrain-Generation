package com.whichonespink.rtg.api.creation;

import java.util.function.Consumer;

import com.google.gson.JsonObject;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Adds an optional section to RTG's world-creation settings through rtg-creation-settings.
 * The provider ID must match its rtg-world-definitions provider. Editors submit detached choices only
 * on confirmation. The parent screen owns the draft until the player confirms RTG Settings.
 */
public interface CreationSettingsExtension {

    String title();

    /**
     * Supplies a translated title while preserving existing plain-title providers.
     */
    default Component titleComponent() {

        return Component.literal(title());
    }

    JsonObject defaults();

    Screen screen(Screen parent, JsonObject settings, Consumer<JsonObject> accepted);
}
