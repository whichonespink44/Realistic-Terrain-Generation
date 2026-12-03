package com.whichonespink.rtg.workbench.fabric;

import net.fabricmc.api.ModInitializer;

import com.whichonespink.rtg.workbench.Workbench;

/**
 * Connects Workbench's shared bootstrap to Fabric's hooks and writable ticket registry.
 */
public final class FabricWorkbench implements ModInitializer {

    @Override
    public void onInitialize() {

        Workbench.register(FabricWorkbenchServerHooks.INSTANCE, FabricPregenerationTicket::register,
            FabricPregenerationTicket::get);
    }
}
