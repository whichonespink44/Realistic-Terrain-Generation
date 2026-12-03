package com.whichonespink.rtg.neoforge;

import java.util.function.BiConsumer;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ColourNetworking;

/**
 * Registers the shared colour codec and sends snapshots after NeoForge players enter the play phase.
 */
public final class NeoForgeColourNetworking implements ColourNetworking {

    private static boolean registered;

    @Override
    public void registerPayload() {

        registered = true;
    }

    static void registerHandlers(RegisterPayloadHandlersEvent event) {

        if (registered) {
            event.registrar("1").optional().playToClient(Snapshot.TYPE, Snapshot.CODEC);
        }
    }

    @Override
    public void onJoin(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        NeoForge.EVENT_BUS.addListener(new JoinCallback(callback)::joined);
    }

    @Override
    public boolean canSend(ServerPlayer player) {

        return player.connection.hasChannel(Snapshot.TYPE);
    }

    @Override
    public void send(ServerPlayer player, Snapshot snapshot) {

        PacketDistributor.sendToPlayer(player, snapshot);
    }

    private record JoinCallback(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        private void joined(PlayerEvent.PlayerLoggedInEvent event) {

            if (event.getEntity() instanceof ServerPlayer player) {
                callback.accept(player.connection, player.level().getServer());
            }
        }
    }
}
