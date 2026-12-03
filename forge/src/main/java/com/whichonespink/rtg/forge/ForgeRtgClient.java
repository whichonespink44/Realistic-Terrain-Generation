package com.whichonespink.rtg.forge;

import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.client.RtgClient;
import com.whichonespink.rtg.config.ui.ConfigScreen;
import com.whichonespink.rtg.config.ui.ConfigUiClient;

/**
 * Connects shared client startup and the Mods screen configuration entry.
 */
final class ForgeRtgClient {

    static void register(FMLJavaModLoadingContext context) {

        RtgClient.initialize();
        FMLClientSetupEvent.getBus(context.getModBusGroup()).addListener(ForgeRtgClient::setup);
        context.registerExtensionPoint(ConfigScreenFactory.class, ForgeRtgClient::configFactory);
    }

    private static ConfigScreenFactory configFactory() {

        return new ConfigScreenFactory(ConfigScreen::create);
    }

    private static void setup(FMLClientSetupEvent event) {

        event.enqueueWork(ForgeRtgClient::initialize);
    }

    private static void initialize() {

        BiomeColourClient.initialize();
        ConfigUiClient.initialize();
    }
}
