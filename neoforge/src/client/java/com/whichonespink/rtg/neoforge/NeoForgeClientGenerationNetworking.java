package com.whichonespink.rtg.neoforge;

import net.minecraft.client.Minecraft;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import com.whichonespink.rtg.config.network.ClientGenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;
import com.whichonespink.rtg.config.ui.GenerationPolicyScreen;

public final class NeoForgeClientGenerationNetworking implements ClientGenerationNetworking {

    @Override
    public void register() {

    }

    static void registerHandlers(RegisterClientPayloadHandlersEvent event) {

        event.register(GenerationProtocol.Response.TYPE, NeoForgeClientGenerationNetworking::receive);
    }

    private static void receive(GenerationProtocol.Response response, IPayloadContext context) {

        GenerationPolicyScreen.receive(response);
    }

    @Override
    public boolean available() {

        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(GenerationProtocol.Request.TYPE);
    }

    @Override
    public void send(GenerationProtocol.Request request) {

        ClientPacketDistributor.sendToServer(request);
    }
}
