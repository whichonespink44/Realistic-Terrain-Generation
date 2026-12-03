package com.whichonespink.rtg.forge;

import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.config.network.ClientGenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;
import com.whichonespink.rtg.config.ui.GenerationPolicyScreen;

public final class ForgeClientGenerationNetworking implements ClientGenerationNetworking {

    @Override
    public void register() {

        ForgeGenerationNetworking.receiver = GenerationPolicyScreen::receive;
    }

    @Override
    public boolean available() {

        var connection = Minecraft.getInstance().getConnection();
        return connection != null && ForgeGenerationNetworking.channel.isRemotePresent(connection.getConnection());
    }

    @Override
    public void send(GenerationProtocol.Request request) {

        ForgeGenerationNetworking.channel.send(request, Minecraft.getInstance().getConnection().getConnection());
    }
}
