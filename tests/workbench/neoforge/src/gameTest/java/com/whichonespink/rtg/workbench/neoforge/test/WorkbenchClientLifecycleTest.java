package com.whichonespink.rtg.workbench.neoforge.test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.colour.LiveColourOverlay;
import com.whichonespink.rtg.workbench.neoforge.NeoForgeWorkbenchClientHooks;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationClientOptions;

/**
 * Checks real client options and key identity in an isolated client configuration directory.
 * Reflection invokes the existing handlers without changing their production visibility.
 */
public final class WorkbenchClientLifecycleTest {

    public static void run(Minecraft client) throws Exception {

        WorkbenchClientCheckRun.begin("Colour key");
        KeyMapping key = (KeyMapping) field(LiveColourOverlay.class, "key").get(null);
        check(key != null && key.getDefaultKey().getValue() == InputConstants.KEY_F8, "F8 default retained");
        check(Arrays.asList(client.options.keyMappings).contains(key), "polling key is the registered instance");
        WorkbenchClientCheckRun.begin("Option recovery");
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
        WorkbenchClientCheckRun.begin("Recovery retry");
        Files.writeString(journal, "invalid json");
        field(PregenerationClientOptions.class, "recovered").setBoolean(null, false);
        invoke(PregenerationClientOptions.class, "tick", client);
        check(Files.exists(journal) && !field(PregenerationClientOptions.class, "recovered").getBoolean(null),
            "failed recovery retains journal for retry");
        Files.writeString(journal, "{\"distance\":8,\"fps\":80,\"pauseOnLostFocus\":false}");
        invoke(PregenerationClientOptions.class, "tick", client);
        check(!Files.exists(journal) && client.options.framerateLimit().get() == 80,
            "recovery retries successfully");
        WorkbenchClientCheckRun.begin("Idle cleanup");
        invoke(PregenerationClientOptions.class, "stopping", client);
        invoke(LiveColourOverlay.class, "disconnected", client);
        check(field(LiveColourOverlay.class, "session").get(null) == null
            && field(LiveColourOverlay.class, "panel").get(null) == null, "idle disconnect clears preview references");
        WorkbenchClientCheckRun.begin("Event forwarding");
        forwarding(client);
        System.out.println(
            "WORKBENCH CLIENT HOOKS PASS: key identity, recovery, failed recovery, retry and idle cleanup");
    }

    private static void forwarding(Minecraft client) throws Exception {

        var seen = new ArrayList<String>();
        var hooks = new NeoForgeWorkbenchClientHooks(new RegisterKeyMappingsEvent(client.options));
        Thread owner = Thread.currentThread();
        hooks.endTick(new Delivery(client, owner, seen, "first"));
        hooks.endTick(new Delivery(client, owner, seen, "second"));
        hooks.disconnected(new Delivery(client, owner, seen, "disconnect"));
        hooks.stopping(new Delivery(client, owner, seen, "stop"));
        NeoForge.EVENT_BUS.post(new ClientTickEvent.Pre());
        check(seen.isEmpty(), "callbacks aren't registered at start tick");
        NeoForge.EVENT_BUS.post(new ClientTickEvent.Post());
        NeoForge.EVENT_BUS.post(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
        NeoForge.EVENT_BUS.post(new ClientStoppingEvent(client));
        check(seen.equals(List.of("first", "second", "stop")),
            "adapter preserves phases/order and ignores logout without a player");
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
