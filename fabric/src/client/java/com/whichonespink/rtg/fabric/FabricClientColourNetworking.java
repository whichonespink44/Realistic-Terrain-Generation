package com.whichonespink.rtg.fabric;

import java.util.function.BiConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;
import com.whichonespink.rtg.platform.ClientColourNetworking;

/**
 * Forwards Fabric colour packets and disconnect events to the shared client runtime.
 * The receiver passes through the context client without adding scheduling or changing connection capture.
 */
public final class FabricClientColourNetworking implements ClientColourNetworking {

    @Override
    public void onDisconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        ClientPlayConnectionEvents.DISCONNECT.register(callback::accept);
    }

    @Override
    public void receive(BiConsumer<Snapshot, Minecraft> callback) {

        ClientPlayNetworking.registerGlobalReceiver(Snapshot.TYPE, new Receiver(callback));
    }

    private record Receiver(BiConsumer<Snapshot, Minecraft> callback)
        implements ClientPlayNetworking.PlayPayloadHandler<Snapshot> {

        @Override
        public void receive(Snapshot payload, ClientPlayNetworking.Context context) {

            callback.accept(payload, context.client());
        }
    }
}
