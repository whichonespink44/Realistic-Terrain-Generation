package com.whichonespink.rtg.fabric;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import com.whichonespink.rtg.platform.ClientHooks;

/**
 * Registers RTG's literal commands and end-of-tick callbacks using Fabric client events.
 * Separate command registrations retain their event order and merge under the shared rtg command root.
 */
public final class FabricClientHooks implements ClientHooks {

    @Override
    public void literalCommand(List<String> path, ToIntFunction<Consumer<Component>> command) {

        ClientCommandRegistrationCallback.EVENT.register(new LiteralCommand(List.copyOf(path), command));
    }

    @Override
    public void endTick(Consumer<Minecraft> callback) {

        ClientTickEvents.END_CLIENT_TICK.register(callback::accept);
    }

    private record LiteralCommand(List<String> path, ToIntFunction<Consumer<Component>> command)
        implements ClientCommandRegistrationCallback, Command<FabricClientCommandSource> {

        @Override
        public void register(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext context) {

            var node = ClientCommands.literal(path.getLast()).executes(this);
            for (int index = path.size() - 2; index >= 0; index--) {
                node = ClientCommands.literal(path.get(index)).then(node);
            }

            dispatcher.register(node);
        }

        @Override
        public int run(CommandContext<FabricClientCommandSource> context) {

            return command.applyAsInt(context.getSource()::sendFeedback);
        }
    }
}
