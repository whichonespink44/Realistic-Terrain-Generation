package com.whichonespink.rtg.platform;

import java.util.function.BiConsumer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;

/**
 * Registers and sends RTG's colour snapshots through the loader's play connection API.
 */
public interface ColourNetworking {

    void registerPayload();

    void onJoin(BiConsumer<ServerGamePacketListenerImpl, MinecraftServer> callback);

    boolean canSend(ServerPlayer player);

    void send(ServerPlayer player, Snapshot snapshot);
}
