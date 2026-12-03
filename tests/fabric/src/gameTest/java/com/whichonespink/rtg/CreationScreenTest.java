package com.whichonespink.rtg;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.creation.CreationSelection;
import com.whichonespink.rtg.config.creation.CreationSettingsScreen;

/**
 * Checks the RTG settings entry in Minecraft's world creation screen.
 *
 * <p>Opens the actual creation controls and checks that Done transfers their values to the parent selection, while
 * cancelling a reset leaves that selection unchanged.
 */
public final class CreationScreenTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(client -> CreateWorldScreen.openFresh(client, CreationScreenTest::close));
        context.waitForScreen(CreateWorldScreen.class);
        context.runOnClient(client -> {
            var parent = (CreateWorldScreen) client.gui.screen();
            var selection = (CreationSelection) parent;
            var selected = new CreationSettings(1.4, .7, -.3, 1.8, false);
            selection.rtg$creation(selected);
            selection.rtg$generation(GenerationPolicies.gameplayFriendly());
            try {
                var type = Class.forName("net.minecraft.client.gui.screens.worldselection.CreateWorldScreen$WorldTab");
                var constructor = type.getDeclaredConstructor(CreateWorldScreen.class);
                constructor.setAccessible(true);
                var tab = constructor.newInstance(parent);
                var field = type.getDeclaredField("customizeTypeButton");
                field.setAccessible(true);
                var button = (Button) field.get(tab);
                require(button.active && button.getMessage().getString().equals("RTG Settings"),
                    "Actual World tab exposes RTG settings");
                var open = type.getDeclaredMethod("openPresetEditor");
                open.setAccessible(true);
                open.invoke(tab);
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }

            require(client.gui.screen() instanceof CreationSettingsScreen, "World tab opens RTG creation screen");
            var editor = (CreationSettingsScreen) client.gui.screen();
            require(editor.getTitle().getString().equals("World Settings"), "World creation title");
            choose(editor, "rtg.generation.preset.directors_cut");
            require(selection.rtg$generation().equals(GenerationPolicies.gameplayFriendly()),
                "Preset clicks remain a draft until Done");
        });
        context.clickScreenButton("Done");
        context.runOnClient(client -> {
            var parent = (CreateWorldScreen) client.gui.screen();
            require(((CreationSelection) parent).rtg$creation().equals(new CreationSettings(1.4, .7, -.3, 1.8, false)),
                "Done preserves selected slider values");
            require(((CreationSelection) parent).rtg$generation().equals(GenerationPolicies.directorsCut()),
                "Done copies selected preset");
            client.setScreenAndShow(new CreationSettingsScreen(parent));
        });
        context.clickScreenButton("Reset world settings");
        context.clickScreenButton("Done");
        context.runOnClient(client -> {
            var parent = (CreateWorldScreen) client.gui.screen();
            require(((CreationSelection) parent).rtg$generation().equals(GenerationPolicies.directorsCut()),
                "Reset world settings leaves generation preset unchanged");
            ((CreationSelection) parent).rtg$creation(new CreationSettings(1.4, .7, -.3, 1.8, false));
            var editor = new CreationSettingsScreen(parent);
            client.setScreenAndShow(editor);
            choose(editor, "rtg.creation.reset");
            choose(editor, "rtg.generation.preset.gameplay_friendly");
        });
        context.clickScreenButton("Cancel");
        context.runOnClient(client -> {
            var parent = (CreateWorldScreen) client.gui.screen();
            require(((CreationSelection) parent).rtg$creation().biomeRegionSize() == 1.4,
                "Cancel discards reset without changing the world selection");
            require(((CreationSelection) parent).rtg$generation().equals(GenerationPolicies.directorsCut()),
                "Cancel discards preset changes");
            client.setScreenAndShow(new TitleScreen());
        });
        System.out.println("SMOKE PASS: World tab, creation sliders, Done and Cancel");
    }

    private static void choose(CreationSettingsScreen screen, String key) {

        String label = Component.translatable(key).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                button.onPress(new KeyEvent(257, 0, 0));
                return;
            }
        }

        throw new AssertionError("Missing creation control: " + key);
    }

    private static void close() {

        net.minecraft.client.Minecraft.getInstance().setScreenAndShow(new TitleScreen());
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
