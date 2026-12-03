package com.whichonespink.rtg.workbench.platform;

import java.util.function.Consumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Registers Workbench's client lifecycle callbacks and key mappings through the loader.
 * Callbacks run synchronously in registration order within their original event phase.
 * A registered key retains its identity for polling and screen input handling.
 */
public interface WorkbenchClientHooks {

    void endTick(Consumer<Minecraft> callback);

    void disconnected(Consumer<Minecraft> callback);

    void stopping(Consumer<Minecraft> callback);

    KeyMapping keyMapping(KeyMapping key);
}
