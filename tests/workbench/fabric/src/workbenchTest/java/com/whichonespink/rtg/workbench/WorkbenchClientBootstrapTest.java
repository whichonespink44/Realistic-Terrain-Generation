package com.whichonespink.rtg.workbench;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Checks the registered client command trees and no-world behavior in a disposable client.
 */
public final class WorkbenchClientBootstrapTest {

    public static void run(Minecraft client) throws Exception {

        check(WorkbenchClient.PANEL_KEY.getDefaultKey().getValue() == InputConstants.KEY_F7, "panel key default");
        var messages = new ArrayList<String>();
        var source = (FabricClientCommandSource) Proxy.newProxyInstance(
            FabricClientCommandSource.class.getClassLoader(), new Class<?>[]{FabricClientCommandSource.class},
            new Source(client, messages));
        for (int i = 0; i < 2; i++) {
            var dispatcher = new CommandDispatcher<FabricClientCommandSource>();
            ClientCommandRegistrationCallback.EVENT.invoker().register(dispatcher, null);
            check(dispatcher.getRoot().getChild("rtgworkbench") != null, "panel command rebuilt");
            check(dispatcher.getRoot().getChild("rtgprofilemark") != null, "profiling command rebuilt");
            check(dispatcher.execute("rtgprofilemark", source) == 0, "default marker rejected outside world");
            check(dispatcher.execute("rtgprofilemark several words here", source) == 0,
                "named marker rejected outside world");
            var parsed = dispatcher.parse("rtgprofilemark several words here", source);
            check(StringArgumentType.getString(parsed.getContext().build("rtgprofilemark several words here"),
                "note").equals("several words here"), "note consumes the full remaining string");
            check(dispatcher.execute("rtgworkbench", source) == 0, "panel command keeps local-world guard");
        }

        check(messages.equals(List.of("Start a JFR recording in-world first.",
            "Start a JFR recording in-world first.", "Start a JFR recording in-world first.",
            "Start a JFR recording in-world first.")), "profiling feedback preserved");
        var next = ClientProfiling.class.getDeclaredField("nextSample");
        next.setAccessible(true);
        next.setLong(null, 123);
        var sample = ClientProfiling.class.getDeclaredMethod("sample", Minecraft.class);
        sample.setAccessible(true);
        sample.invoke(null, client);
        check(next.getLong(null) == 0, "profiling deadline resets without a world");
        System.out.println(
            "WORKBENCH CLIENT BOOTSTRAP PASS: rebuilt commands, greedy notes, feedback, guard and reset");
    }

    private record Source(Minecraft client, List<String> messages) implements InvocationHandler {

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            if (method.getName().equals("getClient")) {
                return client;
            }

            if (method.getName().equals("sendFeedback")) {
                messages.add(((Component) args[0]).getString());
                return null;
            }

            throw new AssertionError("Unexpected client-source method: " + method.getName());
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
