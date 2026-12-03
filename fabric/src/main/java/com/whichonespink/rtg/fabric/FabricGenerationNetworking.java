package com.whichonespink.rtg.fabric;

import net.minecraft.server.level.ServerPlayer;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import com.whichonespink.rtg.config.network.GenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;

public final class FabricGenerationNetworking implements GenerationNetworking {

    @Override
    public void register() {

        PayloadTypeRegistry.serverboundPlay().register(GenerationProtocol.Request.TYPE,
            GenerationProtocol.Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GenerationProtocol.Response.TYPE,
            GenerationProtocol.Response.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GenerationProtocol.Request.TYPE,
            FabricGenerationNetworking::receive);
    }

    private static void receive(GenerationProtocol.Request request, ServerPlayNetworking.Context context) {

        GenerationProtocol.receive(context.player(), request);
    }

    @Override
    public void send(ServerPlayer player, GenerationProtocol.Response response) {

        ServerPlayNetworking.send(player, response);
    }
}
