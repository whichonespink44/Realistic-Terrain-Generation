package com.whichonespink.rtg.workbench.diagnostics;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Adds server-side player and chunk-work context to enabled profiling recordings.
 *
 * <p>At most once per second, each connected player gets a context event with their dimension,
 * seed, position and chunk counts. These events complement ClientProfiling's view of the same run.</p>
 */
public final class ServerProfiling {

    private static long nextSample;

    public static void register(WorkbenchServerHooks hooks) {

        if (!PerformanceDiagnostics.enabled()) {
            return;
        }

        hooks.endTick(ServerProfiling::sample);
    }

    private static void sample(MinecraftServer server) {

        if (!ProfilingEvents.contextEnabled()) {
            nextSample = 0;
            return;
        }

        long now = System.nanoTime();
        if (now < nextSample) {
            return;
        }

        nextSample = now + 1_000_000_000L;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerChunkCache chunks = player.level().getChunkSource();
            ProfilingEvents.Context event = new ProfilingEvents.Context();
            event.side = "server";
            event.dimension = player.level().dimension().identifier().toString();
            event.seed = player.level().getSeed();
            event.x = player.getX();
            event.y = player.getY();
            event.z = player.getZ();
            event.yaw = player.getYRot();
            event.loadedChunks = chunks.getLoadedChunksCount();
            event.pendingMainThreadTasks = chunks.getPendingTasksCount();
            event.renderDistance = server.getPlayerList().getViewDistance();
            event.commit();
        }
    }
}
