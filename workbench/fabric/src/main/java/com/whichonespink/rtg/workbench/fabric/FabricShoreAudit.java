package com.whichonespink.rtg.workbench.fabric;

import net.fabricmc.api.ModInitializer;

import com.whichonespink.rtg.workbench.diagnostics.ShoreAudit;

/**
 * Registers the shore audit in its existing position before server profiling.
 */
public final class FabricShoreAudit implements ModInitializer {

    @Override
    public void onInitialize() {

        ShoreAudit.register(FabricWorkbenchServerHooks.INSTANCE);
    }
}
