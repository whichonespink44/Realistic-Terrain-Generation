package com.whichonespink.rtg.platform;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Registers RTG's server callbacks at the loader's corresponding lifecycle events.
 * Callbacks run synchronously on the event thread, in registration order, without an extra queue or cache.
 */
public interface ServerLifecycleRegistration {

    void starting(Consumer<MinecraftServer> callback);

    void started(Consumer<MinecraftServer> callback);

    void stopped(Consumer<MinecraftServer> callback);

    void levelLoaded(BiConsumer<MinecraftServer, ServerLevel> callback);
}
