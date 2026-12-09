package com.whichonespink.rtg.neoforge.test;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.colour.GrassColourRuntime;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.client.SnowLighting;
import com.whichonespink.rtg.config.ui.ConfigScreen;
import com.whichonespink.rtg.config.ui.GenerationPolicyScreen;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Checks the real client screen factory and dedicated colour synchronization across reconnects.
 */
@Mod(value = "rtg_neoforge_test", dist = Dist.CLIENT)
public final class NeoForgeClientTest {

    private int ticks;
    private int stage;
    private int stageTick;
    private Screen parent;

    public NeoForgeClientTest() {

        if (Boolean.getBoolean("rtg.test.singleplayer")) {
            NeoForge.EVENT_BUS.addListener(new NeoForgeSingleplayerTest()::tick);
        }
        else {
            NeoForge.EVENT_BUS.addListener(this::tick);
        }
    }

    private void tick(ClientTickEvent.Post event) {

        Minecraft client = Minecraft.getInstance();
        if (++ticks > 3600) {
            throw new AssertionError("NeoForge client acceptance timed out at stage " + stage);
        }

        if (stage == 0 && ticks > 100 && client.gui.overlay() == null && client.gui.screen() != null
            && (!NeoForgeClientSignals.enabled() || client.gui.screen() instanceof TitleScreen)) {
            parent = client.gui.screen();
            var mod = ModList.get().getModContainerById("rtg").orElseThrow();
            var factory = mod.getCustomExtension(IConfigScreenFactory.class).orElseThrow();
            Screen screen = factory.createScreen(mod, parent);
            NeoForgeRuntimeTest.check(screen instanceof ConfigScreen, "Mods screen uses shared settings editor");
            client.gui.setScreen(screen);
            stageTick = ticks;
            stage = 1;
        }
        else if (stage == 1 && ticks - stageTick > 30) {
            client.gui.screen().onClose();
            NeoForgeRuntimeTest.check(client.gui.screen() == parent, "config editor returns to parent");
            NeoForgeClientSignals.passed(0);
            NeoForgeRuntimeTest.check(SnowLighting.enabled, "snow renderer fix enabled");
            NeoForgeRuntimeTest.check(!client.getResourcePackRepository().getSelectedIds()
                .contains("rtg:snow_layer_smooth_lighting_fix"), "legacy snow pack absent");
            NeoForgeClientSignals.passed(1);
            connect(client);
            stage = 2;
        }
        else if ((stage == 2 || stage == 4) && client.level != null && client.player != null && snapshot() != null) {
            NeoForgeRuntimeTest.check(client.getSingleplayerServer() == null, "remote server connection");
            NeoForgeRuntimeTest.check(!snapshot().nativeColours().isEmpty(), "server native colours received");
            if (Boolean.getBoolean("rtg.test.climateSync")) {
                var biome = client.level.registryAccess().lookupOrThrow(Registries.BIOME)
                    .getOrThrow(Biomes.TAIGA).value();
                NeoForgeRuntimeTest.check(biome.getModifiedClimateSettings().temperature() == 0.37f,
                    "server runtime climate received on join and reconnect");
                checkNativeSwatch(client, biome);
                System.out.println("RTG_NEOFORGE CLIMATE CLIENT PASS stage=" + stage);
            }

            System.out.println("RTG_NEOFORGE SNAPSHOT PASS seed=" + snapshot().seed()
                + " nativeBiomes=" + snapshot().nativeColours().size());
            NeoForgeClientSignals.passed(stage == 2 ? 2 : 4);
            GenerationPolicyScreen.openCurrent(null);
            stage = stage == 2 ? 20 : 40;
            stageTick = ticks;
        }
        else if ((stage == 20 || stage == 40) && !generationWaiting(client)) {
            NeoForgeRuntimeTest.check("loaded".equals(generationField(client, "status")), "Remote settings read");
            NeoForgeRuntimeTest.check(Boolean.FALSE.equals(generationField(client, "editable")),
                "Non-operator read only");
            try {
                var request = GenerationPolicyScreen.class
                    .getDeclaredMethod("request", boolean.class);
                request.setAccessible(true);
                request.invoke(client.gui.screen(), true);
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }

            stage++;
        }
        else if ((stage == 21 || stage == 41) && !generationWaiting(client)) {
            NeoForgeRuntimeTest.check("denied".equals(generationField(client, "status")),
                "Server rejects a forged save from a non-operator");
            System.out.println("RTG_NEOFORGE GENERATION POLICY PASS: remote read and unauthorized save rejection");
            client.level.disconnect(Component.literal("NeoForge contract check"));
            client.disconnectWithSavingScreen();
            stage = stage == 21 ? 3 : 5;
            stageTick = ticks;
        }
        else if ((stage == 3 || stage == 5) && ticks - stageTick > 10 && client.level == null) {
            NeoForgeRuntimeTest.check(snapshot() == null, "disconnect clears remote palette");
            NeoForgeClientSignals.passed(stage == 3 ? 3 : 5);
            if (stage == 3) {
                connect(client);
                stage = 4;
            }
            else {
                System.out.println(
                    "RTG_NEOFORGE CLIENT PASS: config screen, snow pack, network join, reconnect, cleanup");
                client.stop();
                stage = 6;
            }
        }
    }

    private static boolean generationWaiting(Minecraft client) {

        return Boolean.TRUE.equals(generationField(client, "waiting"));
    }

    private static Object generationField(Minecraft client, String name) {

        try {
            var field = GenerationPolicyScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(client.gui.screen());
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void checkNativeSwatch(Minecraft client, Biome biome) {

        var accessor = (BiomeColoursAccessor) (Object) biome;
        var raw = accessor.rtg$climate();
        var effective = biome.getModifiedClimateSettings();
        var effects = BiomeColours.nativeColours(biome).effects();
        var nativeBiome = new Biome.BiomeBuilder().hasPrecipitation(effective.hasPrecipitation())
            .temperature(effective.temperature()).temperatureAdjustment(effective.temperatureModifier())
            .downfall(effective.downfall()).specialEffects(effects).mobSpawnSettings(biome.getMobSettings())
            .generationSettings(biome.getGenerationSettings()).build();
        try {
            accessor.rtg$climate(new Biome.ClimateSettings(raw.hasPrecipitation(), 0.9f,
                raw.temperatureModifier(), raw.downfall()));
            var type = Class.forName("com.whichonespink.rtg.config.ui.ColourSwatchResolver");
            var constructor = type.getDeclaredConstructor(Minecraft.class, List.class, List.class);
            constructor.setAccessible(true);
            var resolver = constructor.newInstance(client, List.of("biomes", "minecraft:taiga"),
                List.of("minecraft:taiga"));
            var sample = type.getDeclaredMethod("sampleNative", BiomeColourSettings.Field.class);
            sample.setAccessible(true);
            sample.invoke(resolver, BiomeColourSettings.Field.GRASS);
            var colour = type.getDeclaredField("effective");
            colour.setAccessible(true);
            NeoForgeRuntimeTest.check((Integer) colour.get(resolver)
                    == nativeBiome.getGrassColor(client.player.getX(), client.player.getZ()),
                "native swatch reads effective climate despite different raw temperature");
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Native swatch climate fixture", exception);
        }
        finally {
            accessor.rtg$climate(raw);
        }
    }

    private static void connect(Minecraft client) {

        client.options.renderDistance().set(2);
        client.options.framerateLimit().set(60);
        String address = NeoForgeClientSignals.address();
        ConnectScreen.startConnecting(new TitleScreen(), client, ServerAddress.parseString(address),
            new ServerData("RTG NeoForge contracts", address, ServerData.Type.OTHER), false, null);
    }

    private static GrassColourRuntime.Snapshot snapshot() {

        try {
            var field = BiomeColourClient.class.getDeclaredField("remote");
            field.setAccessible(true);
            return (GrassColourRuntime.Snapshot) field.get(null);
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}
