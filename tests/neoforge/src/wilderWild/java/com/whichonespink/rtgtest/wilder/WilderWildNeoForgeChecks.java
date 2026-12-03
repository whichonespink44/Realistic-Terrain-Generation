package com.whichonespink.rtgtest.wilder;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@Mod("rtg_wilder_checks")
public final class WilderWildNeoForgeChecks {

    public WilderWildNeoForgeChecks() {

        NeoForge.EVENT_BUS.addListener(WilderWildNeoForgeChecks::started);
    }

    private static void started(ServerStartedEvent event) {

        WilderWildChecks.run(event.getServer());
    }
}
