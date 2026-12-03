package com.whichonespink.rtg.fabric;

import net.fabricmc.api.ClientModInitializer;

import com.whichonespink.rtg.client.RtgClient;

/**
 * Runs RtgClient's initialization at its existing Fabric client entrypoint position.
 */
public final class FabricRtgClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        RtgClient.initialize();
    }
}
