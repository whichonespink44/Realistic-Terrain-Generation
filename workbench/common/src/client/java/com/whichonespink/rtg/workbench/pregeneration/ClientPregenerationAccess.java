package com.whichonespink.rtg.workbench.pregeneration;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Keeps pregeneration restricted to an unpublished local RTG world with no reload in progress.
 * This implementation is installed by client initialization before any integrated server starts.
 */
public final class ClientPregenerationAccess implements PregenerationAccess {

    @Override
    public boolean canCommand(MinecraftServer server) {

        return server instanceof IntegratedServer local && !local.isPublished()
            && WorkbenchWorldAccess.supported(local) && !TreeNursery.isWorld(server.overworld())
            && !WorldRegeneration.busy();
    }

    @Override
    public boolean isPublished(MinecraftServer server) {

        return server instanceof IntegratedServer local && local.isPublished();
    }
}
