package com.whichonespink.rtg.workbench.world;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;

/**
 * Identifies supported RTG and nursery worlds and checks access to a running local world.
 *
 * <p>Generator support alone doesn't permit editing. requireLocal also checks for a
 * development run and rejects LAN servers. Callers still check the current dimension,
 * player availability and any regeneration already in progress.</p>
 */
public final class WorkbenchWorldAccess {

    public static IntegratedServer requireLocal(Minecraft client) {

        var server = client.getSingleplayerServer();
        if (!RtgPlatform.isDevelopmentEnvironment() || server == null || server.isPublished() || !supported(server)) {
            throw new IllegalStateException("Workbench requires a local development world, not LAN or multiplayer");
        }

        return server;
    }

    public static boolean supported(IntegratedServer server) {

        return server != null && (TreeNursery.isWorld(
            server.overworld()) || server.overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise
            && GenerationIdentity.rtg(noise.generatorSettings()));
    }

    private WorkbenchWorldAccess() {

    }
}
