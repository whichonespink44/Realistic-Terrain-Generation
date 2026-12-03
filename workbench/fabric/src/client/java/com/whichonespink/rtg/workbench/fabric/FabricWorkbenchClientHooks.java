package com.whichonespink.rtg.workbench.fabric;

import java.util.function.Consumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

import com.whichonespink.rtg.platform.RtgClientHooks;
import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;

/**
 * Connects Workbench callbacks to Fabric without queueing work or retaining editor state.
 * End ticks reuse RTG's existing client hook and keys register immediately on Fabric.
 */
public final class FabricWorkbenchClientHooks implements WorkbenchClientHooks {

    public static final FabricWorkbenchClientHooks INSTANCE = new FabricWorkbenchClientHooks();

    @Override
    public void endTick(Consumer<Minecraft> callback) {

        RtgClientHooks.endTick(callback);
    }

    @Override
    public void disconnected(Consumer<Minecraft> callback) {

        ClientPlayConnectionEvents.DISCONNECT.register(new Disconnect(callback)::disconnected);
    }

    @Override
    public void stopping(Consumer<Minecraft> callback) {

        ClientLifecycleEvents.CLIENT_STOPPING.register(callback::accept);
    }

    @Override
    public KeyMapping keyMapping(KeyMapping key) {

        return KeyMappingHelper.registerKeyMapping(key);
    }

    private record Disconnect(Consumer<Minecraft> callback) {

        private void disconnected(ClientPacketListener handler, Minecraft client) {

            callback.accept(client);
        }
    }

    private FabricWorkbenchClientHooks() {

    }
}
