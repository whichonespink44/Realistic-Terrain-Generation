package com.whichonespink.rtg.neoforge;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.platform.ClientHooks;

/**
 * Connects shared literal client commands and end-of-tick callbacks to NeoForge events.
 */
public final class NeoForgeClientHooks implements ClientHooks {

    @Override
    public void literalCommand(List<String> path, ToIntFunction<Consumer<Component>> command) {

        NeoForge.EVENT_BUS.addListener(new LiteralCommand(List.copyOf(path), command)::register);
    }

    @Override
    public void endTick(Consumer<Minecraft> callback) {

        NeoForge.EVENT_BUS.addListener(new Tick(callback)::tick);
    }

    private record Tick(Consumer<Minecraft> callback) {

        private void tick(ClientTickEvent.Post event) {

            callback.accept(Minecraft.getInstance());
        }
    }

    private record LiteralCommand(List<String> path, ToIntFunction<Consumer<Component>> command)
        implements Command<CommandSourceStack> {

        private void register(RegisterClientCommandsEvent event) {

            var node = Commands.literal(path.getLast()).executes(this);
            for (int index = path.size() - 2; index >= 0; index--) {
                node = Commands.literal(path.get(index)).then(node);
            }

            event.getDispatcher().register(node);
        }

        @Override
        public int run(CommandContext<CommandSourceStack> context) {

            return command.applyAsInt(context.getSource().source::sendSystemMessage);
        }
    }
}
