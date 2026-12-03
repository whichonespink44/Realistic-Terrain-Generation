package com.whichonespink.rtg.biome.colour;

import java.lang.reflect.Field;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.server.MinecraftServer;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import com.whichonespink.rtg.platform.RtgColourNetworking;

/**
 * Checks colour packet capability and connection isolation across real client reconnects.
 * Delayed updates use the runtime's queued task so a stale connection can't restore a discarded palette.
 */
public final class ColourNetworkingTest {

    private static Runnable delayed;

    public static void connected(Minecraft client) {

        try {
            var current = (GrassColourRuntime.Snapshot) field("remote").get(null);
            require(current != null, "Joining an RTG world receives its colour snapshot");
            var type = Class.forName(BiomeColourClient.class.getName() + "$PaletteUpdate");
            var constructor = type.getDeclaredConstructor(GrassColourRuntime.Snapshot.class,
                ClientPacketListener.class);
            constructor.setAccessible(true);
            var marker = new GrassColourRuntime.Snapshot(current.seed() + 1, current.colours(),
                current.nativeColours());
            var absent = (Runnable) constructor.newInstance(marker, null);
            absent.run();
            require(field("remote").get(null) == current, "An update without a connection is ignored");
            delayed = (Runnable) constructor.newInstance(marker, client.getConnection());
            delayed.run();
            require(field("remote").get(null) == marker, "A current connection applies its update");
            ((Runnable) constructor.newInstance(current, client.getConnection())).run();
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    public static void disconnected(Minecraft client) {

        require(client.getConnection() == null, "Disconnect test runs after leaving the world");
        try {
            require(field("remote").get(null) == null, "Disconnect clears the server palette");
            require(field("preview").get(null) == null, "Disconnect clears the grass preview");
            require(field("configPreview").get(null) == null, "Disconnect clears the configuration preview");
            delayed.run();
            require(field("remote").get(null) == null, "A queued old update can't restore the disconnected palette");
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    public static void reconnected(Minecraft client) {

        require(client.getConnection() != null, "Reconnect test has a new connection");
        try {
            var current = field("remote").get(null);
            require(current != null, "Reopening receives a fresh snapshot");
            delayed.run();
            require(field("remote").get(null) == current, "An old connection can't overwrite a new palette");
            delayed = null;
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    public static void server(MinecraftServer server) {

        require(!server.getPlayerList().getPlayers().isEmpty(), "Capability test has a joined client");
        for (var player : server.getPlayerList().getPlayers()) {
            require(RtgColourNetworking.canSend(player)
                    == ServerPlayNetworking.canSend(player, GrassColourRuntime.Snapshot.TYPE),
                "Snapshot capability matches Fabric's negotiated channel");
        }

        GrassColourRuntime.refreshAuthoring(server);
    }

    private static Field field(String name) throws ReflectiveOperationException {

        var field = BiomeColourClient.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private ColourNetworkingTest() {

    }
}
