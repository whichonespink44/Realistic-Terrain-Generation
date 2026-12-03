package com.whichonespink.rtg.forge;

import java.util.function.Consumer;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkProtocol;

import com.whichonespink.rtg.config.network.GenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;

public final class ForgeGenerationNetworking implements GenerationNetworking {

    static Channel<CustomPacketPayload> channel;
    static Consumer<GenerationProtocol.Response> receiver;

    @Override
    public void register() {

        channel = ChannelBuilder.named("rtg:generation").optional().payloadChannel()
            .protocol(NetworkProtocol.PLAY).serverbound()
            .addMain(GenerationProtocol.Request.TYPE, GenerationProtocol.Request.CODEC,
                ForgeGenerationNetworking::receive)
            .clientbound()
            .addMain(GenerationProtocol.Response.TYPE, GenerationProtocol.Response.CODEC,
                ForgeGenerationNetworking::respond)
            .build();
    }

    private static void receive(GenerationProtocol.Request request, CustomPayloadEvent.Context context) {

        if (context.getSender() != null) {
            GenerationProtocol.receive(context.getSender(), request);
        }
    }

    private static void respond(GenerationProtocol.Response response, CustomPayloadEvent.Context context) {

        if (receiver != null) {
            receiver.accept(response);
        }
    }

    @Override
    public void send(ServerPlayer player, GenerationProtocol.Response response) {

        channel.send(response, player.connection.getConnection());
    }
}
