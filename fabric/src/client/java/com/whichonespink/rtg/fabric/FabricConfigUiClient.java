package com.whichonespink.rtg.fabric;

import net.fabricmc.api.ClientModInitializer;

import com.whichonespink.rtg.config.ui.ConfigUiClient;

/**
 * Runs ConfigUiClient's initialization at its existing Fabric client entrypoint position.
 */
public final class FabricConfigUiClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        ConfigUiClient.initialize();
    }
}
