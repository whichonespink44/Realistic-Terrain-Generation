package com.whichonespink.rtg.config.network;

import net.minecraft.server.level.ServerPlayer;

public interface GenerationNetworking {

    void register();

    void send(ServerPlayer player, GenerationProtocol.Response response);
}
