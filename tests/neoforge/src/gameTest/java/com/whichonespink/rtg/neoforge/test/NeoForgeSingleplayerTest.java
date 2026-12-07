package com.whichonespink.rtg.neoforge.test;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.creation.CreationSelection;
import com.whichonespink.rtg.config.creation.CreationSettingsScreen;
import com.whichonespink.rtg.config.ui.ConfigScreen;

/**
 * Exercises real creation-screen callbacks, integrated saves and client commands in disposable worlds.
 * Reflection is confined to test access to private screen controls and chat history.
 */
public final class NeoForgeSingleplayerTest {

    private static final CreationSettings CHOICES = new CreationSettings(1.2, 1.1, .1, .9);
    private static final Map<String, String> ADDONS = Map.of("rtg_deeper_oceans",
        "{\"schemaVersion\":1,\"oceanDepth\":40,\"shelfDepth\":20}");
    private int ticks;
    private int stage;
    private int stageTick;
    private String folder;
    private final Set<Object> previousMessages = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean reopened;
    private final NeoForgeClientParityTest parity = new NeoForgeClientParityTest();

    public NeoForgeSingleplayerTest() {

        NeoForgeSingleplayerReport.initialise();
    }

    public void tick(ClientTickEvent.Post event) {

        try {
            runTick(event);
        }
        catch (RuntimeException | Error exception) {
            try {
                parity.restore();
            }
            catch (Exception cleanup) {
                exception.addSuppressed(cleanup);
            }

            NeoForgeSingleplayerReport.failed(exception);
            throw exception;
        }
    }

    private void runTick(ClientTickEvent.Post event) {

        Minecraft client = Minecraft.getInstance();
        if (++ticks > 6000) {
            throw new AssertionError("Single-player acceptance timed out at stage " + stage);
        }

        try {
            if (stage == 0 && ticks > 100 && client.gui.overlay() == null && client.gui.screen() instanceof TitleScreen) {
                client.options.renderDistance().set(2);
                client.options.framerateLimit().set(60);
                stage = 1;
                CreateWorldScreen.openFresh(client, NeoForgeSingleplayerTest::title);
            }
            else if (stage == 1 && client.gui.screen() instanceof CreateWorldScreen screen) {
                NeoForgeSingleplayerReport.begin("Creation controls");
                checkCreation(client, screen);
                NeoForgeSingleplayerReport.begin("New world settings");
                stage = 2;
                var create = CreateWorldScreen.class.getDeclaredMethod("onCreate");
                create.setAccessible(true);
                create.invoke(screen);
            }
            else if ((stage == 2 || stage == 6) && client.level != null && client.player != null) {
                var server = client.getSingleplayerServer();
                NeoForgeRuntimeTest.check(server != null, "integrated server active");
                var source = server.overworld().getChunkSource().getGenerator().getBiomeSource();
                NeoForgeRuntimeTest.check(source instanceof RtgBiomeSource, "created world uses RTG");
                NeoForgeRuntimeTest.check(CHOICES.equals(((RtgBiomeSource) source).creation()),
                    "per-world creation values survive creation and reopen");
                NeoForgeRuntimeTest.check(ADDONS.equals(((RtgBiomeSource) source).addonCreation()),
                    "addon choices survive creation and reopen");
                NeoForgeRuntimeTest.check(server.overworld().getSeed() == 1234567, "chosen seed preserved");
                NeoForgeSingleplayerReport.begin(reopened ? "Reopened commands" : "Commands");
                client.player.connection.sendCommand("rtg config");
                stage = 3;
                stageTick = ticks;
            }
            else if (stage == 3 && client.gui.screen() instanceof ConfigScreen) {
                client.gui.screen().onClose();
                previousMessages.clear();
                for (Object message : messages(client)) {
                    previousMessages.add(message);
                }

                client.player.connection.sendCommand("rtg colours reload");
                stage = 4;
                stageTick = ticks;
            }
            else if (stage == 4 && ticks - stageTick > 30) {
                if (!hasReloadFeedback(client)) {
                    return;
                }

                if (!reopened && Boolean.getBoolean("rtg.test.clientParity") && !parity.tick(client)) {
                    return;
                }

                NeoForgeRuntimeTest.check(hasReloadFeedback(client), "colour reload command feedback");
                System.out.println("RTG_NEOFORGE SINGLEPLAYER COMMAND PASS reopened=" + reopened);
                NeoForgeSingleplayerReport.begin(reopened ? "Final disconnect" : "Disconnect cleanup");
                client.level.disconnect(Component.literal("Single-player acceptance"));
                client.disconnectWithSavingScreen();
                stage = 5;
                stageTick = ticks;
            }
            else if (stage == 5 && client.level == null && client.getSingleplayerServer() == null
                && ticks - stageTick > 20) {
                if (Boolean.getBoolean("rtg.test.clientParity")) {
                    parity.disconnected();
                }

                if (!reopened) {
                    checkRecreation(client);
                    NeoForgeSingleplayerReport.begin("Reopened world settings");
                    reopened = true;
                    stage = 6;
                    client.createWorldOpenFlows().openWorld(folder, NeoForgeSingleplayerTest::title);
                }
                else {
                    System.out.println("RTG_NEOFORGE SINGLEPLAYER PASS: creation controls, save, reopen, commands");
                    stage = 7;
                    parity.restore();
                    NeoForgeSingleplayerReport.shutdown();
                    client.stop();
                }
            }
        }
        catch (Exception exception) {
            throw new AssertionError("Single-player screen contract", exception);
        }
    }

    private void checkCreation(Minecraft client, CreateWorldScreen screen) throws ReflectiveOperationException {

        var state = screen.getUiState();
        var selected = state.getWorldType();
        NeoForgeRuntimeTest.check(state.getSettings().selectedDimensions().overworld()
            .getBiomeSource() instanceof RtgBiomeSource, "fresh creation selects RTG");
        NeoForgeRuntimeTest.check(selected.preset().is(WorldPresets.NORMAL), "fresh creation stays on Default");
        for (var preset : state.getNormalPresetList()) {
            if (preset.preset().is(WorldPresets.LARGE_BIOMES)) {
                state.setWorldType(preset);
                NeoForgeRuntimeTest.check(!(state.getSettings().selectedDimensions().overworld()
                    .getBiomeSource() instanceof RtgBiomeSource), "Large Biomes remains vanilla");
            }
        }

        state.setWorldType(selected);
        state.setName("RTG NeoForge acceptance");
        state.setSeed("1234567");
        folder = state.getTargetFolder();
        var navigation = (TabNavigationBar) field(screen, "tabNavigationBar");
        navigation.selectTab(1, false);
        press(screen, "RTG Settings");
        NeoForgeRuntimeTest.check(client.gui.screen() instanceof CreationSettingsScreen, "RTG settings button");
        var settings = (CreationSettingsScreen) client.gui.screen();
        var initial = ((CreationSelection) screen).rtg$creation();
        double[] values = (double[]) field(settings, "values");
        values[0] = 1.7;
        press(settings, "Cancel");
        NeoForgeRuntimeTest.check(initial.equals(((CreationSelection) screen).rtg$creation()),
            "cancel preserves values");
        navigation = (TabNavigationBar) field(screen, "tabNavigationBar");
        navigation.selectTab(1, false);
        press(screen, "RTG Settings");
        settings = (CreationSettingsScreen) client.gui.screen();
        values = (double[]) field(settings, "values");
        values[0] = CHOICES.biomeRegionSize();
        values[1] = CHOICES.continentalSize();
        values[2] = CHOICES.landOceanBalance();
        values[3] = CHOICES.riverSpacing();
        press(settings, "Done");
        NeoForgeRuntimeTest.check(CHOICES.equals(((CreationSelection) screen).rtg$creation()), "done applies values");
        ((CreationSelection) screen).rtg$addons(ADDONS);
        System.out.println("RTG_NEOFORGE CREATION SCREEN PASS folder=" + folder);
    }

    private void checkRecreation(Minecraft client) throws Exception {

        try (var access = client.getLevelSource().createAccess(folder)) {
            var data = client.createWorldOpenFlows().recreateWorldData(access);
            var screen = CreateWorldScreen.createFromExisting(client, NeoForgeSingleplayerTest::title,
                data.getFirst(), data.getSecond(), null);
            client.setScreenAndShow(screen);
            var selection = (CreationSelection) screen;
            NeoForgeRuntimeTest.check(CHOICES.equals(selection.rtg$creation()), "Re-create restores layout choices");
            NeoForgeRuntimeTest.check(ADDONS.equals(selection.rtg$addons()), "Re-create restores addon choices");
            title();
        }

        System.out.println("RTG_NEOFORGE RECREATION PASS");
    }

    private static void press(Screen screen, String label) {

        Button found = null;
        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                NeoForgeRuntimeTest.check(found == null, "unique button: " + label);
                found = button;
            }
        }

        NeoForgeRuntimeTest.check(found != null && found.active, label + " exists and is enabled");
        found.onPress(null);
    }

    private static Iterable<?> messages(Minecraft client) throws ReflectiveOperationException {

        return (Iterable<?>) field(client.gui.hud.getChat(), "allMessages");
    }

    private boolean hasReloadFeedback(Minecraft client) throws ReflectiveOperationException {

        for (Object message : messages(client)) {
            if (previousMessages.contains(message)) {
                continue;
            }

            var content = (Component) message.getClass().getMethod("content").invoke(message);
            if (content.getString().startsWith("RTG local colours reloaded.")) {
                return true;
            }
        }

        return false;
    }

    static Object field(Object owner, String name) throws ReflectiveOperationException {

        Class<?> type = owner instanceof Class<?> clazz ? clazz : owner.getClass();
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner instanceof Class<?> ? null : owner);
    }

    private static void title() {

        Minecraft.getInstance().gui.setScreen(new TitleScreen());
    }
}
