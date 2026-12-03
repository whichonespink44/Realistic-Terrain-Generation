package com.whichonespink.rtg.config.network;

public interface ClientGenerationNetworking {

    void register();

    boolean available();

    void send(GenerationProtocol.Request request);
}
