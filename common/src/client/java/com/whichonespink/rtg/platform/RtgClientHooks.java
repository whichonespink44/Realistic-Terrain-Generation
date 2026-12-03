package com.whichonespink.rtg.platform;

import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Connects shared client initialization to loader-owned command and tick registration.
 * Each call registers immediately. The facade doesn't queue commands or retain preview state.
 */
public final class RtgClientHooks {

    public static void literalCommand(List<String> path, ToIntFunction<Consumer<Component>> command) {

        Holder.HOOKS.literalCommand(path, command);
    }

    public static void endTick(Consumer<Minecraft> callback) {

        Holder.HOOKS.endTick(callback);
    }

    private static final class Holder {

        private static final ClientHooks HOOKS = load();

        private static ClientHooks load() {

            var providers = ServiceLoader.load(ClientHooks.class, ClientHooks.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a client hooks provider");
            }

            var hooks = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG client hooks providers found");
            }

            return hooks;
        }
    }

    private RtgClientHooks() {

    }
}
