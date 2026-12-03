package com.whichonespink.rtg.forge.test;

import net.minecraftforge.event.TickEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

import com.whichonespink.rtg.config.ui.ConfigScreen;

/**
 * Opens the shared config screen after Forge finishes client loading.
 */
final class ForgeStartupClient {

    private static boolean finished;

    static void register() {

        if (Boolean.getBoolean("rtg.test.forgeColours")) {
            ForgeColourClientChecks.register();
            return;
        }

        TickEvent.RenderTickEvent.Post.BUS.addListener(ForgeStartupClient::tick);
    }

    private static void tick(TickEvent.RenderTickEvent.Post event) {

        Minecraft client = Minecraft.getInstance();
        if (finished || client.gui.overlay() != null || !(client.gui.screen() instanceof TitleScreen)) {
            return;
        }

        finished = true;
        ForgeStartupTest.checks();
        var screen = ConfigScreen.create(client.gui.screen());
        client.setScreenAndShow(screen);
        ForgeStartupTest.require(!screen.children().isEmpty(), "Config widgets initialized");
        ForgeStartupTest.passed();
        client.stop();
    }
}
