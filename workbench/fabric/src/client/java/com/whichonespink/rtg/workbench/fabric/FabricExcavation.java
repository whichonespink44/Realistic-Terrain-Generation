package com.whichonespink.rtg.workbench.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.registries.Registries;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import com.whichonespink.rtg.platform.RtgClientHooks;
import com.whichonespink.rtg.workbench.diagnostics.Excavation;

public final class FabricExcavation {

    private CommandDispatcher<ClientSuggestionProvider> previous;

    public static void register() {

        ClientCommandRegistrationCallback.EVENT.register(FabricExcavation::syntax);
        RtgClientHooks.endTick(new FabricExcavation()::suggestions);
    }

    private void suggestions(Minecraft client) {

        var connection = client.getConnection();
        var commands = connection == null ? null : connection.getCommands();
        if (commands == previous) {
            return;
        }

        previous = commands;
        if (commands == null) {
            return;
        }

        // Fabric loses the client children when it merges an existing server root for completion.
        var root = commands.getRoot().getChild("rtg");
        if (root == null || root.getChild("excavate") == null) {
            return;
        }

        if (root.getChild("config") == null) {
            root.addChild(literal("config").executes(FabricExcavation::suggestion).build());
        }

        if (root.getChild("colours") == null) {
            root.addChild(literal("colours").then(literal("reload").executes(FabricExcavation::suggestion)).build());
        }
    }

    private static LiteralArgumentBuilder<ClientSuggestionProvider> literal(String name) {

        return LiteralArgumentBuilder.literal(name);
    }

    private static int suggestion(CommandContext<ClientSuggestionProvider> context) {

        return 0;
    }

    private static void syntax(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext build) {

        // Fabric consumes unknown arguments under the client /rtg root. Leave execution to the server.
        dispatcher.register(ClientCommands.literal("rtg")
            .then(ClientCommands.literal("excavate")
                .then(ClientCommands.argument("radius", IntegerArgumentType.integer(1, Excavation.MAX_RADIUS))
                    .then(ClientCommands.argument("keep", ResourceArgument.resource(build, Registries.BLOCK))))));
    }
}
