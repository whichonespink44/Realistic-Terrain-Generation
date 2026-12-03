package com.whichonespink.rtg.neoforge;

import net.minecraft.server.level.ServerPlayer;

import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.whichonespink.rtg.config.network.GenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;

public final class NeoForgeGenerationNetworking implements GenerationNetworking {

    @Override
    public void register() {

    }

    static void registerHandlers(RegisterPayloadHandlersEvent event) {

        var registrar = event.registrar("1").optional();
        registrar.playToServer(GenerationProtocol.Request.TYPE, GenerationProtocol.Request.CODEC,
            NeoForgeGenerationNetworking::receive);
        registrar.playToClient(GenerationProtocol.Response.TYPE, GenerationProtocol.Response.CODEC);
    }

    private static void receive(GenerationProtocol.Request request, IPayloadContext context) {

        if (context.player() instanceof ServerPlayer player) {
            GenerationProtocol.receive(player, request);
        }
    }

    @Override
    public void send(ServerPlayer player, GenerationProtocol.Response response) {

        PacketDistributor.sendToPlayer(player, response);
    }
}
