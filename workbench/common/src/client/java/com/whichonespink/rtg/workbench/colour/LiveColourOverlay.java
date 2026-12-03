package com.whichonespink.rtg.workbench.colour;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Manages the live colour editor's launch key and preview lifetime.
 *
 * <p>Hiding the panel keeps its session alive so the player can inspect colours in the world.
 * Opening another Workbench panel, changing world context or starting regeneration cancels the
 * preview. Disconnecting clears the session and client preview state.</p>
 */
public final class LiveColourOverlay {

    static KeyMapping key;
    static LiveColourSession session;
    static LiveColourScreen panel;

    public static void register(WorkbenchClientHooks hooks) {

        key = hooks.keyMapping(new KeyMapping("key.rtg.colours", InputConstants.KEY_F8,
            KeyMapping.Category.register(Rtg.id("live_colours"))));
        hooks.disconnected(LiveColourOverlay::disconnected);
        hooks.endTick(LiveColourOverlay::tick);
    }

    private static void disconnected(Minecraft c) {

        session = null;
        panel = null;
        BiomeColourClient.clearPreview();
    }

    private static void tick(Minecraft c) {

        if (session != null && (c.getSingleplayerServer() != session.server
            || c.level == null
            || !c.level.dimension().equals(Level.OVERWORLD) || WorldRegeneration.busy())) {
            session.cancel();
            session = null;
            panel = null;
            if (c.gui.screen() instanceof LiveColourScreen) {
                c.gui.setScreen(null);
            }
        }

        if (session != null && c.gui.screen() instanceof WorkbenchPanel
            && !(c.gui.screen() instanceof LiveColourScreen)) {
            session.cancel();
            session = null;
            panel = null;
            if (c.gui.screen() instanceof LiveColourScreen) {
                c.gui.setScreen(null);
            }
        }

        if (session != null) {
            session.tick();
        }

        while (key.consumeClick()) {
            if (c.gui.screen() instanceof LiveColourScreen) {
                hide();
            }
            else if (c.gui.screen() == null) {
                open(c);
            }
        }
    }

    public static void open(Minecraft c) {

        try {
            var server = c.getSingleplayerServer();
            if (server == null || server.isPublished() || !WorkbenchWorldAccess.supported(server)
                || TreeNursery.isWorld(server.overworld())
                || c.level == null
                || !c.level.dimension().equals(Level.OVERWORLD) || WorldRegeneration.busy()) {
                throw new IllegalStateException("Requires a local RTG Overworld with no reload in progress");
            }

            if (session == null) {
                session = new LiveColourSession(c);
                panel = new LiveColourScreen(session);
            }

            c.gui.setScreen(panel);
        }
        catch (Exception e) {
            c.gui.chatListener().handleSystemMessage(Component.literal("Colour overlay: " + e.getMessage()), false);
        }
    }

    static void hide() {

        if (session != null) {
            session.flush();
        }

        Minecraft.getInstance().gui.setScreen(null);
    }

    static void finish() {

        session = null;
        panel = null;
        Minecraft.getInstance().gui.setScreen(null);
    }

    static void cancel() {

        if (session != null && !session.saving) {
            session.cancel();
            finish();
        }
    }
}
