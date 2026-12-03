package com.whichonespink.rtg.fabric;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

import com.whichonespink.rtg.platform.ServerLifecycleRegistration;

/**
 * Maps RTG's lifecycle callbacks directly to Fabric's server and level events.
 * Fabric retains ownership of invocation order, event threads and exception propagation.
 */
public final class FabricServerLifecycleRegistration implements ServerLifecycleRegistration {

    @Override
    public void starting(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STARTING.register(callback::accept);
    }

    @Override
    public void started(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STARTED.register(callback::accept);
    }

    @Override
    public void stopped(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STOPPED.register(callback::accept);
    }

    @Override
    public void levelLoaded(BiConsumer<MinecraftServer, ServerLevel> callback) {

        ServerLevelEvents.LOAD.register(callback::accept);
    }
}
