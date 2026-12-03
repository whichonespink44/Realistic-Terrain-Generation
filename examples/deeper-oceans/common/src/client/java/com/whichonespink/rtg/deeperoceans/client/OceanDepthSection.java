package com.whichonespink.rtg.deeperoceans.client;

import java.util.function.Consumer;

import com.google.gson.JsonObject;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.api.creation.CreationSettingsExtension;
import com.whichonespink.rtg.deeperoceans.OceanDepthDefaults;
import com.whichonespink.rtg.deeperoceans.OceanDepthSettings;

/**
 * Registers the creation-only editor. This class is discovered only by the client settings screen.
 */
public final class OceanDepthSection implements CreationSettingsExtension {

    @Override
    public String title() {

        return "Deeper Oceans";
    }

    @Override
    public Component titleComponent() {

        return Component.translatable("rtg_deeper_oceans.title");
    }

    @Override
    public JsonObject defaults() {

        return OceanDepthDefaults.load().json();
    }

    @Override
    public Screen screen(Screen parent, JsonObject settings, Consumer<JsonObject> accepted) {

        return new OceanDepthScreen(parent, OceanDepthSettings.read(settings), accepted);
    }
}
