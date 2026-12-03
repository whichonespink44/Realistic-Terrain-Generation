package com.whichonespink.rtg.platform;

import java.util.ServiceLoader;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Connects common runtime owners to server lifecycle registration.
 *
 * <p>The provider is resolved on first registration. Runtime owners keep their own guards, callback bodies
 * and per-server state. This facade doesn't retain servers or replay events.</p>
 */
public final class RtgServerLifecycle {

    public static void starting(Consumer<MinecraftServer> callback) {

        Holder.REGISTRATION.starting(callback);
    }

    public static void started(Consumer<MinecraftServer> callback) {

        Holder.REGISTRATION.started(callback);
    }

    public static void stopped(Consumer<MinecraftServer> callback) {

        Holder.REGISTRATION.stopped(callback);
    }

    public static void levelLoaded(BiConsumer<MinecraftServer, ServerLevel> callback) {

        Holder.REGISTRATION.levelLoaded(callback);
    }

    private static final class Holder {

        private static final ServerLifecycleRegistration REGISTRATION = load();

        private static ServerLifecycleRegistration load() {

            var providers = ServiceLoader.load(ServerLifecycleRegistration.class,
                ServerLifecycleRegistration.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a server lifecycle provider");
            }

            var registration = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG server lifecycle providers found");
            }

            return registration;
        }
    }

    private RtgServerLifecycle() {

    }
}
