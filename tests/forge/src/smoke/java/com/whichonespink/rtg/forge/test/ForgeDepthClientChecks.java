package com.whichonespink.rtg.forge.test;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.creation.CreationSelection;
import com.whichonespink.rtg.config.creation.CreationSettingsScreen;

/**
 * Exercises the packaged addon's editor and Re-create callbacks without touching authoring worlds.
 */
final class ForgeDepthClientChecks {

    private static final CreationSettings LAYOUT = new CreationSettings(1.2, 1.1, .1, .9);
    private static String folder;
    private static Map<String, String> addons;

    static void creation(Minecraft client, CreateWorldScreen creation) throws ReflectiveOperationException {

        if (!Boolean.getBoolean("rtg.test.depthClient")) {
            return;
        }

        var selection = (CreationSelection) creation;
        selection.rtg$creation(LAYOUT);
        var original = Map.copyOf(selection.rtg$addons());
        var editor = new CreationSettingsScreen(creation);
        client.setScreenAndShow(editor);
        press(editor, "Deeper Oceans");
        Screen depth = client.gui.screen();
        ForgeStartupTest.require(depth.getClass().getSimpleName().equals("OceanDepthScreen"),
            "Addon editor discovered");
        set(depth, "ocean", 40);
        set(depth, "shelf", 20);
        press(depth, "Cancel");
        press(editor, "Cancel");
        ForgeStartupTest.require(selection.rtg$addons().equals(original), "Cancel preserves creation choices");
        editor = new CreationSettingsScreen(creation);
        client.setScreenAndShow(editor);
        press(editor, "Deeper Oceans");
        depth = client.gui.screen();
        set(depth, "ocean", 40);
        set(depth, "shelf", 20);
        press(depth, "Done");
        press(editor, "Done");
        addons = Map.copyOf(selection.rtg$addons());
        ForgeStartupTest.require(addons.containsKey("rtg_deeper_oceans"), "Addon choices copied to creation");
        folder = creation.getUiState().getTargetFolder();
    }

    static void joined(Minecraft client) {

        if (!Boolean.getBoolean("rtg.test.depthClient")) {
            return;
        }

        var server = client.getSingleplayerServer();
        var source = (RtgBiomeSource) server.overworld().getChunkSource().getGenerator().getBiomeSource();
        ForgeStartupTest.require(source.authoring().coast().oceanFloor() == -13, "40-block deeper ocean applied");
        ForgeStartupTest.require(source.authoring().coast().shelfHeight() == 29, "20-block deeper shelf applied");
        ForgeStartupTest.require(source.creation().equals(LAYOUT), "World layout saved");
        ForgeStartupTest.require(source.addonCreation().equals(addons), "Addon choices saved");
    }

    static void disconnected(Minecraft client) throws Exception {

        if (!Boolean.getBoolean("rtg.test.depthClient")) {
            return;
        }

        try (var access = client.getLevelSource().createAccess(folder)) {
            var data = client.createWorldOpenFlows().recreateWorldData(access);
            var recreated = CreateWorldScreen.createFromExisting(client, ForgeDepthClientChecks::title,
                data.getFirst(), data.getSecond(), null);
            client.setScreenAndShow(recreated);
            var selection = (CreationSelection) recreated;
            ForgeStartupTest.require(selection.rtg$creation().equals(LAYOUT), "Re-create restores world layout");
            ForgeStartupTest.require(selection.rtg$addons().equals(addons), "Re-create restores addon choices");
            title();
        }

        System.out.println("RTG FORGE DEPTH CLIENT PASS: editor, saved depths and Re-create");
    }

    private static void set(Screen screen, String name, int value) throws ReflectiveOperationException {

        var field = screen.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(screen, value);
    }

    private static void press(Screen screen, String label) {

        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                ForgeStartupTest.require(button.active, label + " enabled");
                button.onPress(null);
                return;
            }
        }

        throw new AssertionError("Missing button: " + label);
    }

    private static void title() {

        Minecraft.getInstance().setScreenAndShow(new TitleScreen());
    }

    private ForgeDepthClientChecks() {

    }
}
