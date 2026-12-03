package com.whichonespink.rtg.workbench.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandBuildContext;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Keeps profiling independent of the editor's development gate and adapts its client command source.
 */
public final class FabricClientProfiling implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        ClientProfiling.register(FabricWorkbenchClientHooks.INSTANCE);
        ClientCommandRegistrationCallback.EVENT.register(FabricClientProfiling::registerCommands);
    }

    private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher,
                                         CommandBuildContext context) {

        dispatcher.register(ClientCommands.literal("rtgprofilemark")
            .executes(FabricClientProfiling::markWaiting)
            .then(ClientCommands.argument("note", StringArgumentType.greedyString())
                .executes(FabricClientProfiling::markNamed)));
    }

    private static int markWaiting(CommandContext<FabricClientCommandSource> context) {

        return ClientProfiling.mark(context.getSource().getClient(), "waiting for terrain",
            context.getSource()::sendFeedback);
    }

    private static int markNamed(CommandContext<FabricClientCommandSource> context) {

        return ClientProfiling.mark(context.getSource().getClient(), StringArgumentType.getString(context, "note"),
            context.getSource()::sendFeedback);
    }

}
