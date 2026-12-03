package com.whichonespink.rtg.workbench;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.colour.LiveColourOverlay;
import com.whichonespink.rtg.workbench.fabric.FabricWorkbenchClientHooks;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationClientOptions;

/**
 * Checks real client options and key identity in an isolated client configuration directory.
 * Reflection invokes the existing handlers without changing their production visibility.
 */
public final class WorkbenchClientLifecycleTest {

    public static void run(Minecraft client) throws Exception {

        KeyMapping key = (KeyMapping) field(LiveColourOverlay.class, "key").get(null);
        check(key != null && key.getDefaultKey().getValue() == InputConstants.KEY_F8, "F8 default retained");
        check(Arrays.asList(client.options.keyMappings).contains(key), "polling key is the registered instance");
        Path journal = RtgPlatform.getConfigDir().resolve("rtg/workbench/pregeneration-options.json");
        Files.createDirectories(journal.getParent());
        Files.writeString(journal, "{\"distance\":7,\"fps\":70,\"pauseOnLostFocus\":true}");
        field(PregenerationClientOptions.class, "recovered").setBoolean(null, false);
        invoke(PregenerationClientOptions.class, "tick", client);
        check(client.options.renderDistance().get() == 7 && client.options.framerateLimit().get() == 70
            && client.options.pauseOnLostFocus, "startup recovery restores all options");
        check(!Files.exists(journal) && field(PregenerationClientOptions.class, "original").get(null) == null,
            "successful recovery removes journal and clears original");
        check(field(PregenerationClientOptions.class, "recovered").getBoolean(null), "recovery marked complete");
        Files.writeString(journal, "invalid json");
        field(PregenerationClientOptions.class, "recovered").setBoolean(null, false);
        invoke(PregenerationClientOptions.class, "tick", client);
        check(Files.exists(journal) && !field(PregenerationClientOptions.class, "recovered").getBoolean(null),
            "failed recovery retains journal for retry");
        Files.writeString(journal, "{\"distance\":8,\"fps\":80,\"pauseOnLostFocus\":false}");
        invoke(PregenerationClientOptions.class, "tick", client);
        check(!Files.exists(journal) && client.options.framerateLimit().get() == 80,
            "recovery retries successfully");
        invoke(PregenerationClientOptions.class, "stopping", client);
        invoke(LiveColourOverlay.class, "disconnected", client);
        check(field(LiveColourOverlay.class, "session").get(null) == null
            && field(LiveColourOverlay.class, "panel").get(null) == null, "idle disconnect clears preview references");
        forwarding(client);
        System.out.println(
            "WORKBENCH CLIENT HOOKS PASS: key identity, recovery, failed recovery, retry and idle cleanup");
    }

    private static void forwarding(Minecraft client) throws Exception {

        var seen = new ArrayList<String>();
        var hooks = FabricWorkbenchClientHooks.INSTANCE;
        Thread owner = Thread.currentThread();
        hooks.endTick(new Delivery(client, owner, seen, "first"));
        hooks.endTick(new Delivery(client, owner, seen, "second"));
        hooks.disconnected(new Delivery(client, owner, seen, "disconnect"));
        hooks.stopping(new Delivery(client, owner, seen, "stop"));
        ClientTickEvents.START_CLIENT_TICK.invoker().onStartTick(client);
        check(seen.isEmpty(), "callbacks aren't registered at start tick");
        ClientTickEvents.END_CLIENT_TICK.invoker().onEndTick(client);

        // Invoke only the newly registered callback. Other listeners require a live connection.
        var event = ClientPlayConnectionEvents.DISCONNECT;
        Field handlers = event.getClass().getDeclaredField("handlers");
        handlers.setAccessible(true);
        var callbacks = (ClientPlayConnectionEvents.Disconnect[]) handlers.get(event);
        callbacks[callbacks.length - 1].onPlayDisconnect(null, client);
        ClientLifecycleEvents.CLIENT_STOPPING.invoker().onClientStopping(client);
        check(seen.equals(List.of("first", "second", "disconnect", "stop")),
            "adapter preserves phases and callback order");
    }

    private record Delivery(Minecraft expected, Thread owner, List<String> seen, String name)
        implements Consumer<Minecraft> {

        @Override
        public void accept(Minecraft client) {

            check(client == expected && Thread.currentThread() == owner, "direct client/thread forwarding");
            seen.add(name);
        }
    }

    private static Field field(Class<?> type, String name) throws Exception {

        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void invoke(Class<?> type, String name, Minecraft client) throws Exception {

        Method method = type.getDeclaredMethod(name, Minecraft.class);
        method.setAccessible(true);
        method.invoke(null, client);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
