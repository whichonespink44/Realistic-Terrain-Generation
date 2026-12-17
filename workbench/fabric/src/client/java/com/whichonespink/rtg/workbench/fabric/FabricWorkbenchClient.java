package com.whichonespink.rtg.workbench.fabric;

import net.fabricmc.api.ClientModInitializer;

import com.whichonespink.rtg.workbench.WorkbenchClient;

/**
 * Starts shared Workbench client registration at its existing Fabric entrypoint position.
 */
public final class FabricWorkbenchClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        WorkbenchClient.register(FabricWorkbenchClientHooks.INSTANCE);
        FabricExcavation.register();
    }
}
