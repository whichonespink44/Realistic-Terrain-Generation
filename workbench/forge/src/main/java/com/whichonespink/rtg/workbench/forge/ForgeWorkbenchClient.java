package com.whichonespink.rtg.workbench.forge;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Initializes editor hooks when keys can be registered, before the first client tick.
 * Profiling remains active independently of the shared editor's development gate.
 */
public final class ForgeWorkbenchClient {

    public static void register() {

        RegisterKeyMappingsEvent.BUS.addListener(ForgeWorkbenchClient::register);
        RegisterClientCommandsEvent.BUS.addListener(ForgeWorkbenchClient::commands);
    }

    private static void register(RegisterKeyMappingsEvent event) {

        var hooks = new ForgeWorkbenchClientHooks(event);
        WorkbenchClient.register(hooks);
        ClientProfiling.register(hooks);
    }

    private static void commands(RegisterClientCommandsEvent event) {

        event.getDispatcher().register(Commands.literal("rtgprofilemark")
            .executes(ForgeWorkbenchClient::markWaiting)
            .then(Commands.argument("note", StringArgumentType.greedyString())
                .executes(ForgeWorkbenchClient::markNamed)));
    }

    private static int markWaiting(CommandContext<CommandSourceStack> context) {

        return ClientProfiling.mark(Minecraft.getInstance(), "waiting for terrain",
            context.getSource().source::sendSystemMessage);
    }

    private static int markNamed(CommandContext<CommandSourceStack> context) {

        return ClientProfiling.mark(Minecraft.getInstance(), StringArgumentType.getString(context, "note"),
            context.getSource().source::sendSystemMessage);
    }
}
