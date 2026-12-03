package com.whichonespink.rtg.config.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.platform.RtgClientHooks;

/**
 * Temporarily hides the config editor so its draft colours can be viewed in the current world.
 *
 * <p>The editor and exact ClientLevel instance are retained while BiomeColourClient applies the draft.
 * Returning shows the same editor without saving. The draft palette remains visible until the preview is
 * cleared or replaced.
 *
 * <p>A world change clears the preview. After returning to the editor, leaving the ConfigPanel flow also
 * clears it. No player game mode or movement settings are changed.
 */
public final class ColourPreview {

    private static Screen editor;
    private static ClientLevel world;
    private static boolean hidden;

    private ColourPreview() {

    }

    public static void register() {

        RtgClientHooks.endTick(ColourPreview::tick);
    }

    public static void start(Screen screen, ColourOverrides colours) {

        Minecraft client = Minecraft.getInstance();
        if (!BiomeColourClient.canPreviewConfig()) {
            return;
        }

        editor = screen;
        world = client.level;
        BiomeColourClient.previewConfig(colours);
        hidden = true;
        client.setScreenAndShow(null);
    }

    public static boolean active() {

        return hidden && editor != null && Minecraft.getInstance().level == world;
    }

    public static boolean returnToEditor() {

        Minecraft client = Minecraft.getInstance();
        if (!active() || client.gui.screen() != null) {
            return false;
        }

        hidden = false;
        client.setScreenAndShow(editor);
        return true;
    }

    public static void clear() {

        editor = null;
        world = null;
        hidden = false;
        BiomeColourClient.clearConfigPreview();
    }

    private static void tick(Minecraft client) {

        if (editor == null) {
            return;
        }

        if (client.level != world || (!hidden && !(client.gui.screen() instanceof ConfigPanel))) {
            clear();
        }
    }
}
