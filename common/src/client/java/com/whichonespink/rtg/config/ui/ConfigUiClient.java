package com.whichonespink.rtg.config.ui;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.platform.RtgClientHooks;

/**
 * Registers the client config command and the colour preview lifecycle hook.
 *
 * <p>The rtg config command schedules opening the shared ConfigScreen on the client. This entry point makes
 * the editor available in-game without Mod Menu, while ColourPreview tracks returning from world preview.
 */
public final class ConfigUiClient {

    public static void initialize() {

        ColourPreview.register();
        GenerationPolicyScreen.register();
        RtgClientHooks.literalCommand(List.of("rtg", "config"), ConfigUiClient::open);
    }

    private static int open(Consumer<Component> feedback) {

        Minecraft.getInstance().schedule(ConfigUiClient::show);
        return 1;
    }

    private static void show() {

        ConfigScreen.open(null);
    }
}
