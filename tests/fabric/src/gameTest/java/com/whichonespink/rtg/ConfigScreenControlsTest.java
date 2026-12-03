package com.whichonespink.rtg;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.config.ConfigSettings;
import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.ui.ConfigScreen;

/**
 * Exercises numeric fields, sliders, toggles and resets through the config screen's shared draft.
 *
 * <p>Checks invalid input, focus restoration and remote-world restrictions on the client thread. Reflection reaches
 * private controls so the checks cover their responders without changing the screen's public interface.
 */
public final class ConfigScreenControlsTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(ConfigScreenControlsTest::checkControls);
        System.out.println("SMOKE PASS: config numeric controls, toggles, reset, focus and remote editing");
    }

    private static void checkControls(Minecraft client) {

        try {
            var directory = Files.createTempDirectory(client.gameDirectory.toPath(), "config-controls-");
            for (String name : List.of("worldgen", "client", "biome-colours")) {
                Files.copy(FabricLoader.getInstance().getConfigDir()
                    .resolve("rtg").resolve(name + ".json5"), directory.resolve(name + ".json5"));
            }

            var session = new ConfigEditingSession(directory, true);
            var screen = open(client, session);
            var setting = ConfigSettings.ALL.getFirst();
            Object row = rows(screen).getFirst();
            EditBox number = (EditBox) field(row, "number");
            number.setValue("1.40");
            require(session.value(setting).getAsDouble() == 1.4, "Text edits reach the draft");
            Object slider = field(row, "slider");
            require(Math.abs((double) field(slider, "value") - .6) < 1e-12, "Text synchronises the slider");
            number.setValue("-");
            require(!session.valid(setting) && session.text(setting).equals("-"), "Incomplete input is retained");
            require(!((Button) field(screen, "saveButton")).active, "Invalid input disables save");
            set(slider, "value", .5);
            invoke(slider, "applyValue");
            require(number.getValue().equals("1.25") && session.valid(setting),
                "Slider repairs text through responder");
            invoke(row, "reset", Button.class, null);
            row = rows(screen).getFirst();
            require(session.value(setting).getAsDouble() == 1.0, "Reset restores numeric default");
            require(screen.getFocused() == field(row, "number"), "Reset restores focus after rebuilding");
            set(screen, "category", "generation");
            client.setScreenAndShow(screen);
            row = rows(screen).getFirst();
            var inverted = (ConfigSetting) field(row, "setting");
            boolean original = session.value(inverted).getAsBoolean();
            invoke(row, "toggle", Button.class, null);
            require(session.value(inverted).getAsBoolean() != original, "Inverted toggle changes stored boolean");
            require(screen.getFocused() instanceof Button, "Toggle restores focus");
            invoke(rows(screen).getFirst(), "reset", Button.class, null);
            require(session.value(inverted).equals(inverted.defaultValue()), "Toggle reset restores shipped default");
            var remote = new ConfigEditingSession(directory, false);
            screen = open(client, remote);
            require(field(rows(screen).getFirst(), "number") == null,
                "Remote generation has no editable numeric field");
            for (var child : screen.children()) {
                if (child instanceof Button button && button.getMessage().getString().equals("Reset")) {
                    require(!button.active, "Remote reset is disabled");
                }
            }

            set(screen, "category", "client");
            client.setScreenAndShow(screen);
            invoke(rows(screen).getFirst(), "toggle", Button.class, null);
            require(remote.isDirty(), "Client settings remain editable remotely");
            client.setScreenAndShow(new TitleScreen());
        }
        catch (ReflectiveOperationException | IOException exception) {
            throw new AssertionError(exception);
        }
    }

    static ConfigScreen open(Minecraft client, ConfigEditingSession session)
        throws ReflectiveOperationException {

        var constructor = ConfigScreen.class.getDeclaredConstructor(Screen.class, ConfigEditingSession.class);
        constructor.setAccessible(true);
        var screen = constructor.newInstance(new TitleScreen(), session);
        client.setScreenAndShow(screen);
        return screen;
    }

    private static List<?> rows(ConfigScreen screen) throws ReflectiveOperationException {

        return (List<?>) field(screen, "rows");
    }

    private static Field member(Object owner, String name) throws NoSuchFieldException {

        Class<?> type = owner.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
            catch (NoSuchFieldException exception) {
                type = type.getSuperclass();
            }
        }

        throw new NoSuchFieldException(name);
    }

    static Object field(Object owner, String name) throws ReflectiveOperationException {

        return member(owner, name).get(owner);
    }

    static void set(Object owner, String name, Object value) throws ReflectiveOperationException {

        member(owner, name).set(owner, value);
    }

    static void invoke(Object owner, String name) throws ReflectiveOperationException {

        var method = owner.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(owner);
    }

    static void invoke(Object owner, String name, Class<?> type, Object value)
        throws ReflectiveOperationException {

        var method = owner.getClass().getDeclaredMethod(name, type);
        method.setAccessible(true);
        method.invoke(owner, value);
    }

    static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
