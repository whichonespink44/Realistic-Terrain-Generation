package com.whichonespink.rtg.platform;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Registers literal client commands and end-of-tick callbacks through the loader.
 * Command callbacks return their result and send feedback without exposing a loader-specific source.
 */
public interface ClientHooks {

    void literalCommand(List<String> path, ToIntFunction<Consumer<Component>> command);

    void endTick(Consumer<Minecraft> callback);
}
