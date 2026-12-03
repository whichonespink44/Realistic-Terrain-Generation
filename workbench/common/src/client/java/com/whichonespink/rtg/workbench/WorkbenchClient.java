package com.whichonespink.rtg.workbench;

import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.diagnostics.ScreenshotDiagnostics;
import com.whichonespink.rtg.platform.RtgClientHooks;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.colour.LiveColourOverlay;
import com.whichonespink.rtg.workbench.diagnostics.WorkbenchScreenshotDiagnostics;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.map.MapScoutingSession;
import com.whichonespink.rtg.workbench.nursery.NurseryScreen;
import com.whichonespink.rtg.workbench.nursery.TreeCaptureScreen;
import com.whichonespink.rtg.workbench.nursery.TreeThumbnailCache;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;
import com.whichonespink.rtg.workbench.pregeneration.ChunkPregenerator;
import com.whichonespink.rtg.workbench.pregeneration.ClientPregenerationAccess;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationClientOptions;
import com.whichonespink.rtg.workbench.preview.TerrainPreviewScreen;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Registers Workbench's client tools and opens the appropriate authoring screen.
 *
 * <p>Client registration is restricted to development runs. Opening a panel also requires
 * an unpublished local RTG or nursery world. Panel input is handled before WorldRegeneration
 * advances its close, reset and reopen workflow on each client tick.</p>
 */
public final class WorkbenchClient {

    public static KeyMapping PANEL_KEY;
    private static IntegratedServer pendingCapture;

    public static void register(WorkbenchClientHooks hooks) {

        ChunkPregenerator.access(new ClientPregenerationAccess());
        if (!RtgPlatform.isDevelopmentEnvironment()) {
            return;
        }

        ScreenshotDiagnostics.collector = WorkbenchScreenshotDiagnostics::collect;
        PregenerationClientOptions.register(hooks);
        LiveColourOverlay.register(hooks);
        hooks.disconnected(WorkbenchClient::disconnected);
        PANEL_KEY = hooks.keyMapping(new KeyMapping("key.rtg.workbench", InputConstants.KEY_F7,
            KeyMapping.Category.register(Rtg.id("workbench"))));
        RtgClientHooks.literalCommand(List.of("rtgworkbench"), WorkbenchClient::openPanelCommand);
        RtgClientHooks.literalCommand(List.of("rtgworkbench", "nursery"), WorkbenchClient::openCapture);
        hooks.endTick(WorkbenchClient::tick);
    }

    private static int openCapture(Consumer<Component> feedback) {

        Minecraft client = Minecraft.getInstance();
        try {
            pendingCapture = WorkbenchWorldAccess.requireLocal(client);
            return 1;
        }
        catch (RuntimeException exception) {
            feedback.accept(Component.literal(exception.getMessage()));
            return 0;
        }
    }

    private static void disconnected(Minecraft client) {

        pendingCapture = null;
        MapScoutingSession.invalidate();
        TreeThumbnailCache.invalidate(client);
    }

    private static int openPanelCommand(Consumer<Component> feedback) {

        return openPanel(Minecraft.getInstance());
    }

    private static void tick(Minecraft client) {

        if (pendingCapture != null) {
            IntegratedServer requested = pendingCapture;
            pendingCapture = null;
            if (client.getSingleplayerServer() == requested && client.player != null && !requested.isPublished()
                && !WorldRegeneration.busy()) {
                // Chat closes after executing its command, so open on the following tick.
                var parent = client.gui.screen();
                if (parent instanceof ChatScreen) {
                    parent = null;
                }

                client.gui.setScreen(new TreeCaptureScreen(parent));
            }
        }

        while (PANEL_KEY.consumeClick()) {
            if (client.gui.screen() instanceof WorkbenchScreen screen) {
                screen.onClose();
            }
            else if (client.gui.screen() instanceof NurseryScreen screen) {
                screen.onClose();
            }
            else if (client.gui.screen() instanceof TerrainPreviewScreen screen) {
                screen.onClose();
            }
            else if (client.gui.screen() == null) {
                openPanel(client);
            }
        }

        WorldRegeneration.tick(client);
    }


    private static int openPanel(Minecraft client) {

        try {
            WorkbenchWorldAccess.requireLocal(client);
            if (WorldRegeneration.busy() || client.player == null || !client.player.level().dimension().equals(
                Level.OVERWORLD)) {
                throw new IllegalStateException("Open the panel in RTG Overworld when no reset is running");
            }

            client.gui.setScreen(TreeNursery.isWorld(
                client.getSingleplayerServer().overworld()) ? new NurseryScreen() : new WorkbenchScreen());
            return 1;
        }
        catch (Exception e) {
            client.gui.chatListener().handleSystemMessage(Component.literal(e.getMessage()), false);
            return 0;
        }
    }
}
