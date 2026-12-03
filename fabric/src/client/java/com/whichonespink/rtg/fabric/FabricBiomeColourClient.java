package com.whichonespink.rtg.fabric;

import net.fabricmc.api.ClientModInitializer;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;

/**
 * Runs BiomeColourClient's initialization at its existing Fabric client entrypoint position.
 */
public final class FabricBiomeColourClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        BiomeColourClient.initialize();
    }
}
