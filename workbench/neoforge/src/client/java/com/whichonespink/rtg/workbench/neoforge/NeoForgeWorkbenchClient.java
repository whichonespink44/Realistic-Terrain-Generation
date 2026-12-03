package com.whichonespink.rtg.workbench.neoforge;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Initializes editor hooks when keys can be registered, before the first client tick.
 * Profiling remains active independently of the shared editor's development gate.
 */
@Mod(value = "rtg_workbench", dist = Dist.CLIENT)
public final class NeoForgeWorkbenchClient {

    public NeoForgeWorkbenchClient(IEventBus bus) {

        bus.addListener(NeoForgeWorkbenchClient::register);
        NeoForge.EVENT_BUS.addListener(NeoForgeWorkbenchClient::commands);
    }

    private static void register(RegisterKeyMappingsEvent event) {

        var hooks = new NeoForgeWorkbenchClientHooks(event);
        WorkbenchClient.register(hooks);
        ClientProfiling.register(hooks);
    }

    private static void commands(RegisterClientCommandsEvent event) {

        event.getDispatcher().register(Commands.literal("rtgprofilemark")
            .executes(NeoForgeWorkbenchClient::markWaiting)
            .then(Commands.argument("note", StringArgumentType.greedyString())
                .executes(NeoForgeWorkbenchClient::markNamed)));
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
