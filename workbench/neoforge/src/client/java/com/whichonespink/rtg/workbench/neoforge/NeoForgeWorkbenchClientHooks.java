package com.whichonespink.rtg.workbench.neoforge;

import java.util.function.Consumer;

import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.platform.RtgClientHooks;
import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;

/**
 * Connects shared client callbacks during NeoForge's key registration phase.
 * Keys retain their identity, and disconnect cleanup only handles a departing player.
 */
public final class NeoForgeWorkbenchClientHooks implements WorkbenchClientHooks {

    private final RegisterKeyMappingsEvent keys;

    public NeoForgeWorkbenchClientHooks(RegisterKeyMappingsEvent keys) {

        this.keys = keys;
    }

    @Override
    public void endTick(Consumer<Minecraft> callback) {

        RtgClientHooks.endTick(callback);
    }

    @Override
    public void disconnected(Consumer<Minecraft> callback) {

        NeoForge.EVENT_BUS.addListener(new Disconnect(callback)::accept);
    }

    @Override
    public void stopping(Consumer<Minecraft> callback) {

        NeoForge.EVENT_BUS.addListener(new Stopping(callback)::accept);
    }

    @Override
    public KeyMapping keyMapping(KeyMapping key) {

        keys.register(key);
        return key;
    }

    private record Disconnect(Consumer<Minecraft> callback) {

        private void accept(ClientPlayerNetworkEvent.LoggingOut event) {

            if (event.getPlayer() != null) {
                callback.accept(Minecraft.getInstance());
            }
        }
    }

    private record Stopping(Consumer<Minecraft> callback) {

        private void accept(ClientStoppingEvent event) {

            callback.accept(event.getClient());
        }
    }
}
