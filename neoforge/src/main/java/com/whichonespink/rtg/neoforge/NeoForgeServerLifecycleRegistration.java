package com.whichonespink.rtg.neoforge;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import com.whichonespink.rtg.platform.ServerLifecycleRegistration;

/**
 * Forwards synchronous NeoForge server and level events to shared lifecycle owners.
 */
public final class NeoForgeServerLifecycleRegistration implements ServerLifecycleRegistration {

    @Override
    public void starting(Consumer<MinecraftServer> callback) {

        // TerraBlender registers its LOWEST listener during mod construction, before RTG initialization.
        // Run after it has populated surface rules, while levels still have not been created.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, new ServerCallbacks(callback)::starting);
    }

    @Override
    public void started(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new ServerCallbacks(callback)::started);
    }

    @Override
    public void stopped(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new ServerCallbacks(callback)::stopped);
    }

    @Override
    public void levelLoaded(BiConsumer<MinecraftServer, ServerLevel> callback) {

        NeoForge.EVENT_BUS.addListener(new LevelCallback(callback)::loaded);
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
