package com.whichonespink.rtg.neoforge;

import net.minecraft.client.gui.screens.Screen;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.client.RtgClient;
import com.whichonespink.rtg.config.ui.ConfigScreen;
import com.whichonespink.rtg.config.ui.ConfigUiClient;

/**
 * Initializes shared client services and exposes the existing editor through NeoForge's Mods screen.
 */
@Mod(value = "rtg", dist = Dist.CLIENT)
public final class NeoForgeRtgClient implements IConfigScreenFactory {

    public NeoForgeRtgClient(IEventBus bus, ModContainer container) {

        // NeoForge discovers client packs before its client setup event.
        RtgClient.initialize();
        bus.addListener(this::setup);
        bus.addListener(NeoForgeClientColourNetworking::registerHandlers);
        bus.addListener(NeoForgeClientGenerationNetworking::registerHandlers);
        container.registerExtensionPoint(IConfigScreenFactory.class, this);
    }

    private void setup(FMLClientSetupEvent event) {

        event.enqueueWork(NeoForgeRtgClient::initialize);
    }

    private static void initialize() {

        BiomeColourClient.initialize();
        ConfigUiClient.initialize();
    }

    @Override
    public Screen createScreen(ModContainer container, Screen parent) {

        return ConfigScreen.create(parent);
    }
}
