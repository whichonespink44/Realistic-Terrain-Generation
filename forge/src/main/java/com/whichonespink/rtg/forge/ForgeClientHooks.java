package com.whichonespink.rtg.forge;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.platform.ClientHooks;

/**
 * Connects shared literal client commands and end-of-tick callbacks to Forge events.
 */
public final class ForgeClientHooks implements ClientHooks {

    @Override
    public void literalCommand(List<String> path, ToIntFunction<Consumer<Component>> command) {

        RegisterClientCommandsEvent.BUS.addListener(new LiteralCommand(List.copyOf(path), command)::register);
    }

    @Override
    public void endTick(Consumer<Minecraft> callback) {

        TickEvent.ClientTickEvent.Post.BUS.addListener(new Tick(callback)::tick);
    }

    private record Tick(Consumer<Minecraft> callback) {

        private void tick(TickEvent.ClientTickEvent.Post event) {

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
