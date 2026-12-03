package com.whichonespink.rtg.forge.test;

import java.util.Map;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.config.ui.ColourPreview;
import com.whichonespink.rtg.config.ui.ConfigScreen;

/**
 * Exercises the Forge connection, registry climate and reversible client preview in a disposable world.
 */
final class ForgeColourClientChecks {

    private static int stage;
    private static int ticks;
    private static int stageTick;
    private static boolean running;
    private static Biome biome;
    private static BiomeColours.NativeColours nativeColours;
    private static int water;
    private static Object modifierInfo;
    private static Screen editor;

    static void register() {

        ServerStartedEvent.BUS.addListener(ForgeColourClientChecks::serverStarted);
        TickEvent.ClientTickEvent.Post.BUS.addListener(ForgeColourClientChecks::tick);
    }

    private static void serverStarted(ServerStartedEvent event) {

        ForgeClimateTest.run(event.getServer());
        ForgeBopTest.run(event.getServer());
    }

    private static void tick(TickEvent.ClientTickEvent.Post event) {

        if (running) {
            return;
        }

        running = true;
        try {
            advance();
        }
        catch (Exception exception) {
            throw new AssertionError("Forge colour client fixture", exception);
        }
        finally {
            running = false;
        }
    }

    private static void advance() throws Exception {

        Minecraft client = Minecraft.getInstance();
        if (++ticks > 5000) {
            throw new AssertionError("Forge colour checks timed out at stage " + stage);
        }

        if (stage == 0 && ticks > 30 && client.gui.overlay() == null && client.gui.screen() instanceof TitleScreen) {
            stage = 1;
            client.options.renderDistance().set(2);
            client.options.pauseOnLostFocus = false;
            CreateWorldScreen.openFresh(client, ForgeColourClientChecks::title);
        }
        else if (stage == 1 && client.gui.screen() instanceof CreateWorldScreen screen) {
            stage = 2;
            ForgeStartupTest.require(screen.getUiState().getSettings().selectedDimensions().overworld()
                .getBiomeSource() instanceof RtgBiomeSource, "Fresh creation selects RTG");
            screen.getUiState().setName("Forge colour checks");
            screen.getUiState().setSeed("1234");
            ForgeDepthClientChecks.creation(client, screen);
            var create = CreateWorldScreen.class.getDeclaredMethod("onCreate");
            create.setAccessible(true);
            create.invoke(screen);
        }
        else if (stage == 2 && client.gui.screen() instanceof ConfirmScreen screen
            && screen.getTitle().equals(Component.translatable("selectWorld.warning.experimental.title"))) {
            for (var child : screen.children()) {
                if (child instanceof Button button && button.getMessage().equals(CommonComponents.GUI_YES)) {
                    button.onPress(null);
                    break;
                }
            }
        }
        else if (stage == 2 && client.player != null && BiomeColourClient.canPreviewConfig()) {
            ForgeStartupTest.checks();
            ForgeDepthClientChecks.joined(client);
            var registry = client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME);
            var taiga = registry.getOrThrow(Biomes.TAIGA).value();
            ForgeStartupTest.require(taiga.getModifiedClimateSettings().temperature() == 0.37f,
                "Server climate override arrived in the client registry");
            biome = client.level.getBiome(client.player.blockPosition()).value();
            nativeColours = BiomeColours.nativeColours(biome);
            water = biome.getWaterColor();
            modifierInfo = biome.modifiableBiomeInfo().get();
            editor = ConfigScreen.create(null);
            client.setScreenAndShow(editor);
            var draft = new ColourOverrides(new ColourOverrides.Scope(Map.of("water", "#112233"),
                ColourOverrides.GrassOverride.empty()), Map.of(), Map.of());
            ColourPreview.start(editor, draft);
            ForgeStartupTest.require(ColourPreview.active() && client.gui.screen() == null, "Preview opens");
            ForgeStartupTest.require(biome.getWaterColor() == 0xFF112233, "Local preview wins over server colour");
            ForgeStartupTest.require(biome.modifiableBiomeInfo().get() == modifierInfo, "Modifier data is untouched");
            stage = 3;
            stageTick = ticks;
        }
        else if (stage == 3 && ticks - stageTick > 10) {
            ForgeStartupTest.require(ColourPreview.returnToEditor() && client.gui.screen() == editor,
                "Preview returns to the same editor");
            editor.onClose();
            stage = 4;
            stageTick = ticks;
        }
        else if (stage == 4 && ticks - stageTick > 10) {
            ForgeStartupTest.require(!ColourPreview.active() && biome.getWaterColor() == water,
                "Closing preview restores the joined palette");
            ForgeStartupTest.require(biome.modifiableBiomeInfo().get() == modifierInfo,
                "Restoration preserves modifier ownership");
            stage = 5;
            client.level.disconnect(Component.literal("Forge colour checks"));
            client.disconnectWithSavingScreen();
        }
        else if (stage == 5 && client.level == null && client.getSingleplayerServer() == null) {
            ForgeStartupTest.require(!BiomeColourClient.canPreviewConfig(), "Disconnected snapshot cleared");
            ForgeStartupTest.require(biome.getSpecialEffects().equals(nativeColours.effects()),
                "Disconnect restores native effects");
            ForgeStartupTest.require(biome.getAttributes().equals(nativeColours.attributes()),
                "Disconnect restores native attributes");
            ForgeDepthClientChecks.disconnected(client);
            stage = 6;
            System.out.println("RTG FORGE COLOUR CLIENT PASS: snapshot, climate, preview and disconnect");
            ForgeStartupTest.passed();
            client.stop();
        }
    }

    private static void title() {

        Minecraft.getInstance().setScreenAndShow(new TitleScreen());
    }
}

