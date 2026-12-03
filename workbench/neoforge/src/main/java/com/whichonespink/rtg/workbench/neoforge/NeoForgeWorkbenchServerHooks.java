package com.whichonespink.rtg.workbench.neoforge;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Forwards NeoForge server events synchronously in callback registration order.
 * The early startup event captures new-world state before levels are initialized.
 */
public final class NeoForgeWorkbenchServerHooks implements WorkbenchServerHooks {

    public static final NeoForgeWorkbenchServerHooks INSTANCE = new NeoForgeWorkbenchServerHooks();

    @Override
    public void starting(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new Starting(callback)::accept);
    }

    private record Starting(Consumer<MinecraftServer> callback) {

        private void accept(ServerAboutToStartEvent event) {

            callback.accept(event.getServer());
        }
    }

    @Override
    public void started(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new Started(callback)::accept);
    }

    private record Started(Consumer<MinecraftServer> callback) {

        private void accept(ServerStartedEvent event) {

            callback.accept(event.getServer());
        }
    }

    @Override
    public void stopping(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new Stopping(callback)::accept);
    }

    private record Stopping(Consumer<MinecraftServer> callback) {

        private void accept(ServerStoppingEvent event) {

            callback.accept(event.getServer());
        }
    }

    @Override
    public void stopped(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new Stopped(callback)::accept);
    }

    private record Stopped(Consumer<MinecraftServer> callback) {

        private void accept(ServerStoppedEvent event) {

            callback.accept(event.getServer());
        }
    }

    @Override
    public void endTick(Consumer<MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new EndTick(callback)::accept);
    }

    private record EndTick(Consumer<MinecraftServer> callback) {

        private void accept(ServerTickEvent.Post event) {

            callback.accept(event.getServer());
        }
    }

    @Override
    public void commands(CommandRegistration callback) {

        NeoForge.EVENT_BUS.addListener(new Commands(callback)::accept);
    }

    private record Commands(CommandRegistration callback) {

        private void accept(RegisterCommandsEvent event) {

            callback.register(event.getDispatcher(), event.getBuildContext(), event.getCommandSelection());
        }
    }

    @Override
    public void playerJoined(Consumer<ServerPlayer> callback) {

        NeoForge.EVENT_BUS.addListener(new Join(callback)::accept);
    }

    private record Join(Consumer<ServerPlayer> callback) {

        private void accept(PlayerEvent.PlayerLoggedInEvent event) {

            if (event.getEntity() instanceof ServerPlayer player) {
                callback.accept(player);
            }
        }
    }

    @Override
    public void chunkLoaded(BiConsumer<ServerLevel, LevelChunk> callback) {

        NeoForge.EVENT_BUS.addListener(new Load(callback)::accept);
    }

    private record Load(BiConsumer<ServerLevel, LevelChunk> callback) {

        private void accept(ChunkEvent.Load event) {

            if (event.getLevel() instanceof ServerLevel level) {
                callback.accept(level, event.getChunk());
            }
        }
    }

    @Override
    public void chunkUnloaded(BiConsumer<ServerLevel, LevelChunk> callback) {

        NeoForge.EVENT_BUS.addListener(new Unload(callback)::accept);
    }

    private record Unload(BiConsumer<ServerLevel, LevelChunk> callback) {

        private void accept(ChunkEvent.Unload event) {

            if (event.getLevel() instanceof ServerLevel level) {
                callback.accept(level, event.getChunk());
            }
        }
    }

    private NeoForgeWorkbenchServerHooks() {

    }
}
