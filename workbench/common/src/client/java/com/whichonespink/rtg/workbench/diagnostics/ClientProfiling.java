package com.whichonespink.rtg.workbench.diagnostics;


import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;

/**
 * Adds client position, chunk counts and player markers to enabled profiling recordings.
 *
 * <p>Context is sampled at most once per second while a player and level are present.
 * The rtgprofilemark command records a short note at the player's position, making an observed
 * stall easier to locate alongside the timing events.</p>
 */
public final class ClientProfiling {

    private static long nextSample;

    public static void register(WorkbenchClientHooks hooks) {

        if (!PerformanceDiagnostics.enabled()) {
            return;
        }

        hooks.endTick(ClientProfiling::sample);
    }

    public static int mark(Minecraft client, String note, Consumer<Component> feedback) {

        if (!PerformanceDiagnostics.enabled()) {
            feedback.accept(Component.literal("Enable Performance diagnostics in Workbench and restart first."));
            return 0;
        }

        ProfilingEvents.Marker event = new ProfilingEvents.Marker();
        if (!event.isEnabled() || client.player == null) {
            feedback.accept(Component.literal("Start a JFR recording in-world first."));
            return 0;
        }

        event.note = note.substring(0, Math.min(note.length(), 256));
        event.x = client.player.getX();
        event.y = client.player.getY();
        event.z = client.player.getZ();
        event.commit();
        feedback.accept(Component.literal("Performance marker recorded: " + event.note));
        return 1;
    }

    private static void sample(Minecraft client) {

        if (!ProfilingEvents.contextEnabled() || client.player == null || client.level == null) {
            nextSample = 0;
            return;
        }

        long now = System.nanoTime();
        if (now < nextSample) {
            return;
        }

        nextSample = now + 1_000_000_000L;
        ProfilingEvents.Context event = new ProfilingEvents.Context();
        event.side = "client";
        event.dimension = client.level.dimension().identifier().toString();
        event.x = client.player.getX();
        event.y = client.player.getY();
        event.z = client.player.getZ();
        event.yaw = client.player.getYRot();
        event.loadedChunks = client.level.getChunkSource().getLoadedChunksCount();
        event.pendingMainThreadTasks = -1;
        event.renderDistance = client.options.renderDistance().get();
        event.commit();
    }
}
