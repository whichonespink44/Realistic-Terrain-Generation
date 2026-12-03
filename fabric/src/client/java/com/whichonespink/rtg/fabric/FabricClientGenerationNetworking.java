package com.whichonespink.rtg.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import com.whichonespink.rtg.config.network.ClientGenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;
import com.whichonespink.rtg.config.ui.GenerationPolicyScreen;

public final class FabricClientGenerationNetworking implements ClientGenerationNetworking {

    @Override
    public void register() {

        ClientPlayNetworking.registerGlobalReceiver(GenerationProtocol.Response.TYPE,
            FabricClientGenerationNetworking::receive);
    }

    private static void receive(GenerationProtocol.Response response, ClientPlayNetworking.Context context) {

        GenerationPolicyScreen.receive(response);
    }

    @Override
    public boolean available() {

        return ClientPlayNetworking.canSend(GenerationProtocol.Request.TYPE);
    }

    @Override
    public void send(GenerationProtocol.Request request) {

        ClientPlayNetworking.send(request);
    }
}
