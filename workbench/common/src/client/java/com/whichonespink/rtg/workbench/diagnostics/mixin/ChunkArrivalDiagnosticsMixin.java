package com.whichonespink.rtg.workbench.diagnostics.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;

import com.whichonespink.rtg.workbench.diagnostics.ProfilingEvents;

/**
 * Records when a chunk-with-light packet has finished being applied on the client.
 *
 * <p>The event identifies the chunk and dimension for comparison with queue and frame timings.
 * It marks packet handling completion, not completion of the chunk's rendered mesh.</p>
 */
@Mixin(ClientPacketListener.class)
public abstract class ChunkArrivalDiagnosticsMixin {

    @Inject(method = "handleLevelChunkWithLight", at = @At("RETURN"))
    private void rtg$recordArrival(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {

        if (!ProfilingEvents.arrivalEnabled()) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return;
        }

        ProfilingEvents.ChunkArrival event = new ProfilingEvents.ChunkArrival();
        event.chunkX = packet.getX();
        event.chunkZ = packet.getZ();
        event.dimension = client.level.dimension().identifier().toString();
        event.commit();
    }
}
