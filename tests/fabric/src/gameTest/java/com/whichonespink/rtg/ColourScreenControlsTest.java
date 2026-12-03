package com.whichonespink.rtg;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonPrimitive;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.ui.ColourConfigScreen;
import com.whichonespink.rtg.config.ui.ConfigColourPicker;

import static com.whichonespink.rtg.ConfigScreenControlsTest.field;
import static com.whichonespink.rtg.ConfigScreenControlsTest.invoke;
import static com.whichonespink.rtg.ConfigScreenControlsTest.require;
import static com.whichonespink.rtg.ConfigScreenControlsTest.set;

/**
 * Exercises colour controls through a shared config draft on the client thread.
 *
 * <p>Checks inheritance, swatch source labels, picker acceptance and cancellation, and incomplete advanced input
 * across screen rebuilds. Reflection reaches the controls without adding test accessors to the screen.
 */
public final class ColourScreenControlsTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(ColourScreenControlsTest::checkControls);
        System.out.println("SMOKE PASS: colour inheritance, swatch tooltips, native fallback and advanced input");
    }

    private static void checkControls(Minecraft client) {

        try {
            var directory = Files.createTempDirectory(client.gameDirectory.toPath(), "colour-controls-");
            for (String name : List.of("worldgen", "client")) {
                Files.copy(FabricLoader.getInstance().getConfigDir().resolve("rtg").resolve(name + ".json5"),
                    directory.resolve(name + ".json5"));
            }

            Files.writeString(directory.resolve("biome-colours.json5"), "{}");
            var session = new ConfigEditingSession(directory, true);
            var global = List.of("global");
            var mod = List.of("namespaces", "missing");
            var biome = List.of("biomes", "missing:test_biome");
            session.setColour(global, "water", "#123456");
            session.setColour(mod, "water", "#ABCDEF");
            session.setColour(biome, "water", "INHERIT");
            var owner = ConfigScreenControlsTest.open(client, session);
            var screen = new ColourConfigScreen(owner, session);
            set(screen, "scope", biome);
            int changes = session.changes().size();
            client.setScreenAndShow(screen);
            require(session.changes().size() == changes, "Building colour controls does not edit the draft");
            Object water = row(screen, "water");
            require(field(water, "effective").equals(0xabcdef), "Biome inherits mod colour");
            require(tooltip(water).equals(Component.translatable("rtg.config.colour.swatch_mod_default").getString()),
                "Inherited swatch names the mod source");
            invoke(water, "setMode", String.class, "CUSTOM");
            require(client.gui.screen() instanceof ConfigColourPicker, "Custom mode opens the colour picker");
            require(field(client.gui.screen(), "original").equals(0xabcdef), "Picker starts from inherited swatch");
            client.gui.screen().onClose();
            require(client.gui.screen() == screen && field(row(screen, "water"), "rule").equals("INHERIT"),
                "Cancelling the picker preserves the inherited rule and returns to its editor");
            invoke(row(screen, "water"), "setMode", String.class, "CUSTOM");
            var picker = client.gui.screen();
            ((EditBox[]) field(picker, "inputs"))[0].setValue("#789ABC");
            invoke(picker, "use", Button.class, null);
            require(client.gui.screen() == screen && field(row(screen, "water"), "effective").equals(0x789abc),
                "Accepting the picker updates the row through the shared draft");
            session.setColour(biome, "water", "GLOBAL");
            client.setScreenAndShow(screen);
            water = row(screen, "water");
            require(field(water, "effective").equals(0x123456), "Global mode bypasses mod override");
            require(tooltip(water).equals(Component.translatable("rtg.config.colour.swatch_global_default").getString()),
                "Global tooltip is a simple source label");
            session.setColour(biome, "water", "#010203");
            client.setScreenAndShow(screen);
            water = row(screen, "water");
            require(field(water, "effective").equals(0x010203) && tooltip(water) == null,
                "Custom swatch has its exact colour and no tooltip");
            session.setColour(biome, "water", "NATIVE");
            client.setScreenAndShow(screen);
            water = row(screen, "water");
            require(field(water, "effective") == null && tooltip(water) == null,
                "Unavailable native biome uses a checkerboard without tooltip");
            invoke(water, "reset", Button.class, null);
            require(field(row(screen, "water"), "effective").equals(0xabcdef), "Reset restores inheritance");
            set(screen, "scope", global);
            set(screen, "advanced", true);
            session.setGrass(global, "strength", new JsonPrimitive("-"));
            screen.showInvalid();
            client.setScreenAndShow(screen);
            Object strength = row(screen, "grass_variation.strength");
            invoke(strength, "grassChanged", String.class, "1.");
            client.setScreenAndShow(screen);
            require(hasInput(screen, "1."), "Advanced text retains its spelling after rebuilding");
            strength = row(screen, "grass_variation.strength");
            invoke(strength, "grassChanged", String.class, "-");
            require(!session.colourWarnings().isEmpty(), "Incomplete advanced input remains invalid");
            client.setScreenAndShow(screen);
            require(hasInput(screen, "-"), "Incomplete advanced input survives rebuilding");
            invoke(row(screen, "grass_variation.strength"), "reset", Button.class, null);
            require(session.colourWarnings().isEmpty(), "Advanced reset removes invalid value");
            require(((Map<?, ?>) field(screen, "inputs")).isEmpty(), "Advanced reset clears raw input cache");
            client.setScreenAndShow(new TitleScreen());
        }
        catch (ReflectiveOperationException | IOException exception) {
            throw new AssertionError(exception);
        }
    }

    private static boolean hasInput(ColourConfigScreen screen, String text) {

        for (var child : screen.children()) {
            if (child instanceof EditBox box && box.getValue().equals(text)) {
                return true;
            }
        }

        return false;
    }

    private static Object row(ColourConfigScreen screen, String key) throws ReflectiveOperationException {

        for (Object row : (List<?>) field(screen, "rows")) {
            if (field(row, "key").equals(key)) {
                return row;
            }
        }

        throw new AssertionError("Missing colour row: " + key);
    }

    private static String tooltip(Object row) throws ReflectiveOperationException {

        var method = row.getClass().getDeclaredMethod("swatchTooltip");
        method.setAccessible(true);
        Component tooltip = (Component) method.invoke(row);
        return tooltip == null ? null : tooltip.getString();
    }
}
