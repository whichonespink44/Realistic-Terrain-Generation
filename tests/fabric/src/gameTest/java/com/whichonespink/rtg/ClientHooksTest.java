package com.whichonespink.rtg;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.config.ui.ColourPreview;
import com.whichonespink.rtg.config.ui.ConfigScreen;

/**
 * Exercises registered client commands and preview cleanup inside a connected RTG world.
 * The command source captures feedback while the real client owns scheduling, screens and tick events.
 */
public final class ClientHooksTest {

    private static final List<String> FEEDBACK = new ArrayList<>();

    public static void run(ClientGameTestContext context) {

        try {
            context.runOnClient(ClientHooksTest::commands);
            context.waitForScreen(ConfigScreen.class);
            context.runOnClient(ClientHooksTest::preview);
            context.waitTicks(2);
            context.runOnClient(ClientHooksTest::cleared);
        }
        catch (Exception exception) {
            throw new AssertionError(exception);
        }

        System.out.println("SMOKE PASS: client commands, scheduled config opening and preview tick cleanup");
    }

    private static void commands(Minecraft client) throws Exception {

        var dispatcher = ClientCommands.getActiveDispatcher();
        require(dispatcher != null, "Connected client has a command dispatcher");
        var source = (FabricClientCommandSource) Proxy.newProxyInstance(
            FabricClientCommandSource.class.getClassLoader(), new Class<?>[]{FabricClientCommandSource.class},
            ClientHooksTest::sourceCall);
        FEEDBACK.clear();
        require(dispatcher.execute("rtg colours reload", source) == 1, "Colour reload returns success");
        require(FEEDBACK.equals(List.of("RTG local colours reloaded.")), "Reload feedback remains unchanged");
        require(dispatcher.execute("rtg config", source) == 1, "Config command returns success");
        require(!(client.gui.screen() instanceof ConfigScreen), "Config opening remains scheduled");
    }

    private static Object sourceCall(Object proxy, Method method, Object[] args) {

        if (method.getName().equals("sendFeedback")) {
            FEEDBACK.add(((Component) args[0]).getString());
            return null;
        }

        throw new AssertionError("Unexpected command source access: " + method.getName());
    }

    private static void preview(Minecraft client) {

        var editor = client.gui.screen();
        require(editor instanceof ConfigScreen, "Scheduled command opens the config editor");
        ColourPreview.start(editor, ColourOverrides.empty());
        require(ColourPreview.active() && client.gui.screen() == null, "Preview hides the editor in the same world");
        require(ColourPreview.returnToEditor(), "Preview can return to its editor");
        require(client.gui.screen() == editor, "Return preserves the exact editor instance");
        client.setScreenAndShow(null);
    }

    private static void cleared(Minecraft client) throws Exception {

        var editor = ColourPreview.class.getDeclaredField("editor");
        editor.setAccessible(true);
        require(editor.get(null) == null, "End-of-tick callback clears preview after leaving the editor");
        require(!ColourPreview.active(), "Preview is inactive after cleanup");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private ClientHooksTest() {

    }
}
