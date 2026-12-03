package com.whichonespink.rtg.forge;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.listener.Priority;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import com.whichonespink.rtg.platform.ServerLifecycleRegistration;

/**
 * Forwards synchronous Forge server and level events to shared lifecycle owners.
 */
public final class ForgeServerLifecycleRegistration implements ServerLifecycleRegistration {

    @Override
    public void starting(Consumer<MinecraftServer> callback) {

        // Run late in server preparation, before levels are created.
        ServerAboutToStartEvent.BUS.addListener(Priority.LOWEST, new ServerCallbacks(callback)::starting);
    }

    @Override
    public void started(Consumer<MinecraftServer> callback) {

        ServerStartedEvent.BUS.addListener(new ServerCallbacks(callback)::started);
    }

    @Override
    public void stopped(Consumer<MinecraftServer> callback) {

        ServerStoppedEvent.BUS.addListener(new ServerCallbacks(callback)::stopped);
    }

    @Override
    public void levelLoaded(BiConsumer<MinecraftServer, ServerLevel> callback) {

        LevelEvent.Load.BUS.addListener(new LevelCallback(callback)::loaded);
    }

    private record ServerCallbacks(Consumer<MinecraftServer> callback) {

        private void starting(ServerAboutToStartEvent event) {

            callback.accept(event.getServer());
        }

        private void started(ServerStartedEvent event) {

            callback.accept(event.getServer());
        }

        private void stopped(ServerStoppedEvent event) {

            callback.accept(event.getServer());
        }
    }

    private record LevelCallback(BiConsumer<MinecraftServer, ServerLevel> callback) {

        private void loaded(LevelEvent.Load event) {

            if (event.getLevel() instanceof ServerLevel level) {
                callback.accept(level.getServer(), level);
            }
        }
    }
}
