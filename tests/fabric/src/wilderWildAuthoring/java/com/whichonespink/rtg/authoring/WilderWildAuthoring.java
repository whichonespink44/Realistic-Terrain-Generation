package com.whichonespink.rtg.authoring;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

import com.whichonespink.rtgtest.wilder.WilderWildChecks;

public final class WilderWildAuthoring implements ModInitializer {

    @Override
    public void onInitialize() {

        if (Boolean.getBoolean("rtg.wilderAuthoringCheck")) {
            ServerLifecycleEvents.SERVER_STARTED.register(WilderWildChecks::run);
        }
    }
}
