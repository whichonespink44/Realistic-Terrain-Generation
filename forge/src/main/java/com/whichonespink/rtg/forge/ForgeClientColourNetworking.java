package com.whichonespink.rtg.forge;

import java.util.function.BiConsumer;

import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ClientColourNetworking;

/**
 * Delivers snapshots on the client thread and retains the departing connection for palette restoration.
 */
public final class ForgeClientColourNetworking implements ClientColourNetworking {

    private static BiConsumer<Snapshot, Minecraft> receiver;

    private static void receiveSnapshot(Snapshot snapshot) {

        receiver.accept(snapshot, Minecraft.getInstance());
    }

    @Override
    public void receive(BiConsumer<Snapshot, Minecraft> callback) {

        receiver = callback;
        ForgeColourNetworking.receiver = ForgeClientColourNetworking::receiveSnapshot;
    }

    @Override
    public void onDisconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(new Disconnect(callback)::disconnected);
    }

    private record Disconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        private void disconnected(ClientPlayerNetworkEvent.LoggingOut event) {

            if (event.getPlayer() != null) {
                callback.accept(event.getPlayer().connection, Minecraft.getInstance());
            }
        }
    }
}
