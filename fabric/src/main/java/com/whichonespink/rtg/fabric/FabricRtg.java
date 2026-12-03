package com.whichonespink.rtg.fabric;

import net.fabricmc.api.ModInitializer;

import com.whichonespink.rtg.Rtg;

/**
 * Starts RTG's common registrations at Fabric's main initialization entrypoint.
 */
public final class FabricRtg implements ModInitializer {

    @Override
    public void onInitialize() {

        Rtg.initialize();
    }
}
