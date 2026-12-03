package com.whichonespink.rtg.config.network;

import java.io.IOException;
import java.util.ServiceLoader;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;

/**
 * Optional play protocol. World paths and permissions are resolved exclusively on the server.
 */
public final class GenerationProtocol {

    private static final GenerationNetworking NETWORK = ServiceLoader.load(GenerationNetworking.class)
        .findFirst().orElseThrow();

    public static void register() {

        NETWORK.register();
    }

    public static void receive(ServerPlayer player, Request request) {

        var server = player.level().getServer();
        if (!(server.overworld().getChunkSource().getGenerator().getBiomeSource() instanceof RtgBiomeSource source)) {
            NETWORK.send(player, new Response(request.id(), false, "", "", "", "unavailable"));
            return;
        }

        boolean editable = server.isSingleplayerOwner(player.nameAndId())
            || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
        try {
            var root = server.getWorldPath(LevelResource.ROOT);
            var file = WorldGenerationFile.load(root, source.generationPolicies());
            String status = "loaded";
            if (!request.replacement().isEmpty()) {
                if (!editable) {
                    status = "denied";
                }
                else if (!file.revision().equals(request.revision())) {
                    status = "conflict";
                }
                else {
                    var replacement = GenerationPolicies.fromJson(
                        JsonParser.parseString(request.replacement()).getAsJsonObject());
                    file.save(replacement);
                    source.savedGeneration(replacement);
                    file = WorldGenerationFile.load(root, source.generationPolicies());
                    status = "saved";
                }
            }

            NETWORK.send(player, new Response(request.id(), editable, file.revision(),
                file.policies().toJson().toString(), source.generationPolicies().toJson().toString(), status));
        }
        catch (IOException | JsonParseException | IllegalArgumentException | IllegalStateException exception) {
            Rtg.LOGGER.warn("Could not edit world generation settings", exception);
            NETWORK.send(player, new Response(request.id(), false, "", "", "", "failed"));
        }
    }

    public record Request(int id, String revision, String replacement) implements CustomPacketPayload {

        public static final Type<Request> TYPE = new Type<>(Rtg.id("generation_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = new RequestCodec();

        @Override
        public Type<Request> type() {

            return TYPE;
        }
    }

    private static final class RequestCodec implements StreamCodec<RegistryFriendlyByteBuf, Request> {

        @Override
        public Request decode(RegistryFriendlyByteBuf buffer) {

            return new Request(buffer.readVarInt(), buffer.readUtf(64), buffer.readUtf(8192));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, Request value) {

            buffer.writeVarInt(value.id());
            buffer.writeUtf(value.revision(), 64);
            buffer.writeUtf(value.replacement(), 8192);
        }
    }

    public record Response(int id, boolean editable, String revision, String saved, String active, String status)
        implements CustomPacketPayload {

        public static final Type<Response> TYPE = new Type<>(Rtg.id("generation_response"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Response> CODEC = new ResponseCodec();

        @Override
        public Type<Response> type() {

            return TYPE;
        }
    }

    private static final class ResponseCodec implements StreamCodec<RegistryFriendlyByteBuf, Response> {

        @Override
        public Response decode(RegistryFriendlyByteBuf buffer) {

            return new Response(buffer.readVarInt(), buffer.readBoolean(), buffer.readUtf(64),
                buffer.readUtf(8192), buffer.readUtf(8192), buffer.readUtf(32));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, Response value) {

            buffer.writeVarInt(value.id());
            buffer.writeBoolean(value.editable());
            buffer.writeUtf(value.revision(), 64);
            buffer.writeUtf(value.saved(), 8192);
            buffer.writeUtf(value.active(), 8192);
            buffer.writeUtf(value.status(), 32);
        }
    }

    private GenerationProtocol() {

    }
}
