package com.whichonespink.rtg.neoforge;

import java.util.function.BiConsumer;

import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ClientColourNetworking;

/**
 * Delivers snapshots on the client thread and retains the departing connection for palette restoration.
 */
public final class NeoForgeClientColourNetworking implements ClientColourNetworking {

    private static BiConsumer<Snapshot, Minecraft> receiver;

    static void registerHandlers(RegisterClientPayloadHandlersEvent event) {

        event.register(Snapshot.TYPE, NeoForgeClientColourNetworking::receiveSnapshot);
    }

    private static void receiveSnapshot(Snapshot snapshot, IPayloadContext context) {

        receiver.accept(snapshot, Minecraft.getInstance());
    }

    @Override
    public void receive(BiConsumer<Snapshot, Minecraft> callback) {

        receiver = callback;
    }

    @Override
    public void onDisconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        NeoForge.EVENT_BUS.addListener(new Disconnect(callback)::disconnected);
    }

    private record Disconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        private void disconnected(ClientPlayerNetworkEvent.LoggingOut event) {

            if (event.getPlayer() != null) {
                callback.accept(event.getPlayer().connection, Minecraft.getInstance());
            }
        }
    }
}
