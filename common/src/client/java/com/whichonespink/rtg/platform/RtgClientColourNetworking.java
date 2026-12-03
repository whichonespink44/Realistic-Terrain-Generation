package com.whichonespink.rtg.platform;

import java.util.ServiceLoader;
import java.util.function.BiConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;

/**
 * Provides the loader adapter for colour synchronization on the client side.
 * The lazy provider holds no world or connection state. Callbacks retain their original event thread.
 */
public final class RtgClientColourNetworking {

    public static void onDisconnect(BiConsumer<ClientPacketListener, Minecraft> callback) {

        Holder.NETWORKING.onDisconnect(callback);
    }

    public static void receive(BiConsumer<Snapshot, Minecraft> callback) {

        Holder.NETWORKING.receive(callback);
    }

    private static final class Holder {

        private static final ClientColourNetworking NETWORKING = load();

        private static ClientColourNetworking load() {

            var providers = ServiceLoader.load(ClientColourNetworking.class,
                ClientColourNetworking.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a ClientColourNetworking provider");
            }

            var networking = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG ClientColourNetworking providers found");
            }

            return networking;
        }
    }

    private RtgClientColourNetworking() {

    }
}
