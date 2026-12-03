package com.whichonespink.rtg.workbench.fabric;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Forwards Fabric events directly to Workbench without extra queues or retained lifecycle state.
 */
public final class FabricWorkbenchServerHooks implements WorkbenchServerHooks {

    public static final FabricWorkbenchServerHooks INSTANCE = new FabricWorkbenchServerHooks();

    @Override
    public void commands(CommandRegistration callback) {

        CommandRegistrationCallback.EVENT.register(callback::register);
    }

    @Override
    public void playerJoined(Consumer<ServerPlayer> callback) {

        ServerPlayConnectionEvents.JOIN.register(new PlayerJoin(callback)::joined);
    }

    private record PlayerJoin(Consumer<ServerPlayer> callback) {

        private void joined(ServerGamePacketListenerImpl handler, PacketSender sender, MinecraftServer server) {

            callback.accept(handler.player);
        }
    }

    @Override
    public void starting(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STARTING.register(callback::accept);
    }

    @Override
    public void started(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STARTED.register(callback::accept);
    }

    @Override
    public void stopping(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STOPPING.register(callback::accept);
    }

    @Override
    public void stopped(Consumer<MinecraftServer> callback) {

        ServerLifecycleEvents.SERVER_STOPPED.register(callback::accept);
    }

    @Override
    public void endTick(Consumer<MinecraftServer> callback) {

        ServerTickEvents.END_SERVER_TICK.register(callback::accept);
    }

    @Override
    public void chunkLoaded(BiConsumer<ServerLevel, LevelChunk> callback) {

        ServerChunkEvents.CHUNK_LOAD.register(new ChunkLoad(callback)::loaded);
    }

    @Override
    public void chunkUnloaded(BiConsumer<ServerLevel, LevelChunk> callback) {

        ServerChunkEvents.CHUNK_UNLOAD.register(callback::accept);
    }

    private record ChunkLoad(BiConsumer<ServerLevel, LevelChunk> callback) {

        private void loaded(ServerLevel level, LevelChunk chunk, boolean fresh) {

            callback.accept(level, chunk);
        }
    }

    private FabricWorkbenchServerHooks() {

    }
}
