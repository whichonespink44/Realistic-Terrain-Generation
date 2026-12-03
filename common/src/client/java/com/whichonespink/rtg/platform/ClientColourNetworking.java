package com.whichonespink.rtg.platform;

import java.util.function.BiConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import com.whichonespink.rtg.biome.colour.GrassColourRuntime.Snapshot;

/**
 * Registers client colour callbacks without moving their scheduling or connection checks into the loader.
 */
public interface ClientColourNetworking {

    void onDisconnect(BiConsumer<ClientPacketListener, Minecraft> callback);

    void receive(BiConsumer<Snapshot, Minecraft> callback);
}
