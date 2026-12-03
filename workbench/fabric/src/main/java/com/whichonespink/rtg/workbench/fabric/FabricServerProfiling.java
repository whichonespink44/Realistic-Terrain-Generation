package com.whichonespink.rtg.workbench.fabric;

import net.fabricmc.api.ModInitializer;

import com.whichonespink.rtg.workbench.diagnostics.ServerProfiling;

/**
 * Retains server profiling's original position in Fabric's main entrypoint list.
 */
public final class FabricServerProfiling implements ModInitializer {

    @Override
    public void onInitialize() {

        ServerProfiling.register(FabricWorkbenchServerHooks.INSTANCE);
    }
}
