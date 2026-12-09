package com.whichonespink.rtg.neoforge.test;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.client.RtgClient;
import com.whichonespink.rtg.client.SnowLighting;
import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.ConfigSettings;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.ui.ColourPreview;
import com.whichonespink.rtg.config.ui.ConfigScreen;
import com.whichonespink.rtg.platform.RtgPlatform;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;

import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

/**
 * Checks editor persistence, temporary palettes, resource reloads and real screenshot metadata locally.
 * Only the isolated acceptance instance's config directory and screenshots are written.
 */
public final class NeoForgeClientParityTest {

    private boolean running;
    private int stage;
    private int ticks;
    private Screen editor;
    private Biome biome;
    private ModifiableBiomeInfo.BiomeInfo nativeInfo;
    private int water;
    private GameType mode;
    private boolean flying;
    private boolean diagnostics;
    private CompletableFuture<Void> reload;
    private CompletableFuture<Component> screenshot;
    private Path screenshotPath;
    private boolean diagnosticsChanged;
    private String originalSetting;
    private static final String SETTING_ID = "worldgen.world_creation.biome_region_size";
    private final ColourOverrides draft = new ColourOverrides(
        new ColourOverrides.Scope(Map.of("water", "#112233"), ColourOverrides.GrassOverride.empty()), Map.of(),
        Map.of());

    public boolean tick(Minecraft client) throws Exception {

        if (running) {
            return false;
        }

        running = true;
        try {
            return runTick(client);
        }
        finally {
            running = false;
        }
    }

    private boolean runTick(Minecraft client) throws Exception {

        ticks++;
        if (stage == 0 && BiomeColourClient.canPreviewConfig()) {
            client.options.pauseOnLostFocus = false;
            NeoForgeSingleplayerReport.begin("Config editing");
            edit(client);
            NeoForgeSingleplayerReport.begin("Colour preview");
            editor = ConfigScreen.create(null);
            client.setScreenAndShow(editor);
            biome = client.level.getBiome(client.player.blockPosition()).value();
            water = biome.getWaterColor();
            nativeInfo = biome.modifiableBiomeInfo().get();
            mode = client.gameMode.getPlayerMode();
            flying = client.player.getAbilities().flying;
            ColourPreview.start(editor, draft);
            check(ColourPreview.active() && client.gui.screen() == null,
                "preview hides editor: " + client.gui.screen());
            check(biome.getWaterColor() == 0xFF112233, "draft water colour applied: actual=" + Integer.toHexString(
                biome.getWaterColor()) + " biome=" + client.level.getBiome(client.player.blockPosition()).unwrapKey());
            stage = 1;
            ticks = 0;
        }
        else if (stage == 1 && ticks > 10) {
            check(client.gameMode.getPlayerMode() == mode && client.player.getAbilities().flying == flying,
                "preview preserves game mode and flight");
            check(ColourPreview.returnToEditor() && client.gui.screen() == editor, "same editor restored");
            editor.onClose();
            stage = 2;
            ticks = 0;
        }
        else if (stage == 2 && ticks > 10) {
            check(!ColourPreview.active() && biome.getWaterColor() == water, "leaving editor restores palette");
            check(biome.modifiableBiomeInfo().get() == nativeInfo, "palette leaves biome modifier data untouched");
            NeoForgeSingleplayerReport.begin("Resource reload");
            reload = client.reloadResourcePacks();
            stage = 3;
        }
        else if (stage == 3 && reload.isDone() && client.gui.overlay() == null) {
            reload.join();
            check(biome.getWaterColor() == water, "resource reload preserves palette");
            check(SnowLighting.enabled, "snow renderer fix survives reload");
            check(!client.getResourcePackRepository().getSelectedIds().contains("rtg:snow_layer_smooth_lighting_fix"),
                "legacy snow pack remains absent after reload");
            NeoForgeSingleplayerReport.begin("Screenshot metadata");
            diagnostics = RtgClient.embedScreenshotDebugData;
            diagnosticsChanged = true;
            RtgClient.embedScreenshotDebugData = true;
            capture(client, "rtg-metadata.png");
            stage = 4;
        }
        else if (stage == 4) {
            if (screenshot.isDone()) {
                screenshot.join();
                JsonObject data = ScreenshotMetadata.read(screenshotPath);
                check(data != null && data.get("seed").getAsLong() == 1234567
                        && data.has("applied_settings") && data.has("camera"),
                    "screenshot carries seed, applied settings and camera data");
                System.out.println("RTG_NEOFORGE SCREENSHOT METADATA PASS " + screenshotPath);
                NeoForgeSingleplayerReport.begin("Plain screenshot");
                RtgClient.embedScreenshotDebugData = false;
                capture(client, "rtg-plain.png");
                stage = 5;
                ticks = 0;
            }
        }
        else if (stage == 5 && screenshot.isDone()) {
            screenshot.join();
            check(ScreenshotMetadata.read(screenshotPath) == null, "disabled diagnostics leave plain PNG");
            RtgClient.embedScreenshotDebugData = diagnostics;
            diagnosticsChanged = false;
            ColourPreview.start(editor, draft);
            check(ColourPreview.active(), "preview active before disconnect");
            System.out.println("RTG_NEOFORGE CLIENT PARITY PASS: editing, preview, reload, screenshots");
            stage = 6;
            return true;
        }

        return stage == 6;
    }

    public void disconnected() throws ReflectiveOperationException {

        check(!ColourPreview.active(), "disconnect ends preview");
        check(NeoForgeSingleplayerTest.field(ColourPreview.class, "editor") == null, "disconnect releases editor");
        check(NeoForgeSingleplayerTest.field(BiomeColourClient.class, "configPreview") == null,
            "disconnect clears draft palette");
    }

    private void edit(Minecraft client) throws Exception {

        Screen screen = ConfigScreen.create(null);
        client.setScreenAndShow(screen);
        var session = (ConfigEditingSession) NeoForgeSingleplayerTest.field(screen, "session");
        var setting = setting();
        String original = session.text(setting);
        originalSetting = original;
        input(screen).setValue("9");
        check(session.firstInvalid() != null, "out-of-range value rejected");
        check(!button(screen, "review").active, "invalid draft cannot save");
        input(screen).setValue("1.25");
        press(screen, "review");
        press(client.gui.screen(), "save");
        check(!session.isDirty(), "review saves draft");
        var loaded = new ConfigEditingSession(RtgPlatform.getConfigDir().resolve("rtg"), true);
        check(loaded.value(setting).getAsDouble() == 1.25, "saved number reloads from disk");
        press(screen, "reset_section");
        press(client.gui.screen(), "reset");
        check(session.value(setting).getAsDouble() == 1, "section reset changes draft");
        press(screen, "discard");
        press(client.gui.screen(), "discard");
        check(session.value(setting).getAsDouble() == 1.25 && !session.isDirty(), "discard restores saved value");
        input(screen).setValue(original);
        press(screen, "review");
        press(client.gui.screen(), "save");
        screen.onClose();
        System.out.println("RTG_NEOFORGE CONFIG EDIT PASS: validation, save, reset, discard");
    }

    private static ConfigSetting setting() {

        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.id().equals(SETTING_ID)) {
                return setting;
            }
        }

        throw new AssertionError("Missing setting: " + SETTING_ID);
    }

    private static EditBox input(Screen screen) {

        String label = Component.translatable(setting().translation()).getString();
        EditBox found = null;
        for (var child : screen.children()) {
            if (child instanceof EditBox box && box.getMessage().getString().equals(label)) {
                check(found == null, "numeric field is unique");
                found = box;
            }
        }

        check(found != null, "numeric field exists for " + SETTING_ID);
        return found;
    }

    private static Button button(Screen screen, String key) {

        String label = Component.translatable("rtg.config." + key).getString();
        Button found = null;
        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                check(found == null, "button is unique: " + label);
                found = button;
            }
        }

        check(found != null, "button exists: " + label);
        return found;
    }

    private static void press(Screen screen, String key) {

        Button button = button(screen, key);
        check(button.active, key + " enabled");
        button.onPress(null);
    }

    private void capture(Minecraft client, String name) {

        screenshot = new CompletableFuture<>();
        screenshotPath = client.gameDirectory.toPath().resolve("screenshots").resolve(name);
        Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1, this::captured);
    }

    private void captured(Component message) {

        screenshot.complete(message);
    }

    public void restore() throws Exception {

        ColourPreview.clear();
        if (diagnosticsChanged) {
            RtgClient.embedScreenshotDebugData = diagnostics;
            diagnosticsChanged = false;
        }

        if (originalSetting != null) {
            var session = new ConfigEditingSession(RtgPlatform.getConfigDir().resolve("rtg"), true);
            session.setNumber(setting(), originalSetting);
            if (session.isDirty()) {
                check(session.save().successful(), "restore original config value");
            }

            originalSetting = null;
        }
    }

    private static void check(boolean condition, String description) {

        NeoForgeRuntimeTest.check(condition, description);
    }
}
