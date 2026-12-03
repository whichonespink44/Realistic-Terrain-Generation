package com.whichonespink.rtg.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.whichonespink.rtg.Rtg;

/**
 * Starts shared registration while NeoForge's registries are writable, before world resources load.
 */
@Mod("rtg")
public final class NeoForgeRtg {

    private boolean initialized;

    public NeoForgeRtg(IEventBus bus) {

        bus.addListener(this::register);
        bus.addListener(NeoForgeBuiltinPackRegistration::addPacks);
        bus.addListener(NeoForgeColourNetworking::registerHandlers);
        bus.addListener(NeoForgeGenerationNetworking::registerHandlers);
    }

    private void register(RegisterEvent event) {

        if (!initialized) {
            initialized = true;
            Rtg.initialize();
        }
    }
}
