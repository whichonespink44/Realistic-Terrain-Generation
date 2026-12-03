package com.whichonespink.rtg.neoforge.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import io.netty.channel.ChannelFuture;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConnectionListener;

/**
 * Exchanges invocation-specific milestones with the isolated client runner.
 * Interactive fixtures don't publish signals or change their connection address.
 */
final class NeoForgeClientSignals {

    static boolean enabled() {

        return System.getProperty("rtg.test.clientFixture") != null;
    }

    static void register() {

        if (enabled()) {
            NeoForge.EVENT_BUS.addListener(NeoForgeClientSignals::stopped);
            Thread watcher = new Thread(NeoForgeClientSignals::watchOwner, "client-test-owner");
            watcher.setDaemon(true);
            watcher.start();
        }
    }

    private static void watchOwner() {

        String value = System.getenv("RTG_TEST_OWNER_PID");
        if (value == null) {
            return;
        }

        var owner = ProcessHandle.of(Long.parseLong(value));
        if (owner.isPresent()) {
            owner.get().onExit().join();
        }

        // The owner can't clean up after a forced exit, so disposable children terminate themselves.
        Runtime.getRuntime().halt(1);
    }

    static void ready(MinecraftServer server) {

        if (enabled()) {
            try {
                var field = ServerConnectionListener.class.getDeclaredField("channels");
                field.setAccessible(true);
                var channels = (List<?>) field.get(server.getConnection());
                for (Object entry : channels) {
                    var channel = (ChannelFuture) entry;
                    if (channel.channel().localAddress() instanceof InetSocketAddress address) {
                        write("ready", Integer.toString(address.getPort()));
                        return;
                    }
                }

                throw new IllegalStateException("No bound TCP listener");
            }
            catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Couldn't read the test server's bound port", exception);
            }
        }
    }

    private static void stopped(ServerStoppedEvent event) {

        write("server-stopped", "");
    }

    static void passed(int group) {

        if (enabled()) {
            write("client-" + group, "");
        }
    }

    static String address() {

        if (!enabled()) {
            return "127.0.0.1:25587";
        }

        try {
            String ready = Files.readString(directory().resolve("ready"));
            String prefix = System.getProperty("rtg.test.invocation") + "\n";
            if (!ready.startsWith(prefix)) {
                throw new IllegalStateException("Server readiness belongs to another invocation");
            }

            int port = Integer.parseInt(ready.substring(prefix.length()));
            if (port < 1 || port > 65535) {
                throw new IllegalStateException("Invalid server port: " + port);
            }

            return "127.0.0.1:" + port;
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Path directory() {

        return Path.of(System.getProperty("rtg.test.clientFixture"));
    }

    private static void write(String name, String value) {

        try {
            Path temporary = directory().resolve(name + ".tmp");
            Files.writeString(temporary, System.getProperty("rtg.test.invocation") + "\n" + value);
            Files.move(temporary, directory().resolve(name), StandardCopyOption.ATOMIC_MOVE);
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private NeoForgeClientSignals() {

    }
}
