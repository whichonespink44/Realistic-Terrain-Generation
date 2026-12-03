package com.whichonespink.rtg.platform;

import java.util.ServiceLoader;
import java.util.function.BiConsumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;

/**
 * Provides the loader adapter for colour synchronization on the server side.
 * The lazy provider holds no world or connection state. Callbacks retain their original event thread.
 */
public final class RtgColourNetworking {

    public static void registerPayload() {

        Holder.NETWORKING.registerPayload();
    }

    public static void onJoin(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback) {

        Holder.NETWORKING.onJoin(callback);
    }

    public static boolean canSend(ServerPlayer player) {

        return Holder.NETWORKING.canSend(player);
    }

    public static void send(ServerPlayer player, Snapshot snapshot) {

        Holder.NETWORKING.send(player, snapshot);
    }

    private static final class Holder {

        private static final ColourNetworking NETWORKING = load();

        private static ColourNetworking load() {

            var providers = ServiceLoader.load(ColourNetworking.class,
                ColourNetworking.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a ColourNetworking provider");
            }

            var networking = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG ColourNetworking providers found");
            }

            return networking;
        }
    }

    private RtgColourNetworking() {

    }
}
