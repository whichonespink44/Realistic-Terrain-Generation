package com.whichonespink.rtg.fabric;

import java.util.function.BiConsumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ColourNetworking;

/**
 * Uses Fabric's clientbound play channel for RTG colour snapshots.
 * Join callbacks run directly on Fabric's event thread. Callers retain their capability and snapshot guards.
 */
public final class FabricColourNetworking implements ColourNetworking {

    @Override
    public void registerPayload() {

        PayloadTypeRegistry.clientboundPlay().register(Snapshot.TYPE, Snapshot.CODEC);
    }

    @Override
    public void onJoin(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        ServerPlayConnectionEvents.JOIN.register(new JoinCallback(callback));
    }

    @Override
    public boolean canSend(ServerPlayer player) {

        return ServerPlayNetworking.canSend(player, Snapshot.TYPE);
    }

    @Override
    public void send(ServerPlayer player, Snapshot snapshot) {

        ServerPlayNetworking.send(player, snapshot);
    }

    private record JoinCallback(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback)
        implements ServerPlayConnectionEvents.Join {

        @Override
        public void onPlayReady(ServerGamePacketListenerImpl handler, PacketSender sender, MinecraftServer server) {

            callback.accept(handler, server);
        }
    }
}
