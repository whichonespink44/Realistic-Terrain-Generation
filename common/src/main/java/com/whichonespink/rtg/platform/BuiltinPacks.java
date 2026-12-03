package com.whichonespink.rtg.platform;

import java.util.ServiceLoader;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Exposes bundled-pack registration without changing the callers' startup order.
 *
 * <p>The loader adapter is resolved on first use. Registration results pass back to each owner, which
 * retains its missing-resource error and decides whether its pack should be registered.</p>
 */
public final class BuiltinPacks {

    public static boolean optionalDataPack(Identifier id, Component title) {

        return Holder.REGISTRATION.optionalDataPack(id, title);
    }

    public static boolean requiredResourcePack(Identifier id, Component title) {

        return Holder.REGISTRATION.requiredResourcePack(id, title);
    }

    private static final class Holder {

        private static final BuiltinPackRegistration REGISTRATION = load();

        private static BuiltinPackRegistration load() {

            var providers = ServiceLoader.load(BuiltinPackRegistration.class,
                BuiltinPackRegistration.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a built-in pack registration provider");
            }

            var registration = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG built-in pack registration providers found");
            }

            return registration;
        }
    }

    private BuiltinPacks() {

    }
}
