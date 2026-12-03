package com.whichonespink.rtg.forge;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkProtocol;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ColourNetworking;

/**
 * Registers the shared colour codec and sends snapshots after Forge players enter the play phase.
 */
public final class ForgeColourNetworking implements ColourNetworking {

    private static Channel<CustomPacketPayload> channel;
    static Consumer<Snapshot> receiver;

    @Override
    public void registerPayload() {

        channel = ChannelBuilder.named("rtg:colours").optional().payloadChannel()
            .protocol(NetworkProtocol.PLAY).clientbound()
            .addMain(Snapshot.TYPE, Snapshot.CODEC, ForgeColourNetworking::receive).build();
    }

    private static void receive(Snapshot snapshot, CustomPayloadEvent.Context context) {

        if (receiver == null) {
            throw new IllegalStateException("RTG client colour receiver is not initialized");
        }

        receiver.accept(snapshot);
    }

    @Override
    public void onJoin(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(new JoinCallback(callback)::joined);
    }

    @Override
    public boolean canSend(ServerPlayer player) {

        return channel.isRemotePresent(player.connection.getConnection());
    }

    @Override
    public void send(ServerPlayer player, Snapshot snapshot) {

        channel.send(snapshot, player.connection.getConnection());
    }

    private record JoinCallback(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        private void joined(PlayerEvent.PlayerLoggedInEvent event) {

            if (event.getEntity() instanceof ServerPlayer player) {
                callback.accept(player.connection, player.level().getServer());
            }
        }
    }
}
