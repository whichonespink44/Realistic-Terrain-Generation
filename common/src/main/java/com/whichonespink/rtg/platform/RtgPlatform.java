package com.whichonespink.rtg.platform;

import java.nio.file.Path;
import java.util.Optional;
import java.util.ServiceLoader;

import com.whichonespink.pinklib.platform.PinkPlatform;

/**
 * Gives shared RTG code access to the active loader's paths and mod information.
 *
 * <p>The provider is resolved lazily so callers can use it before RTG's entry point runs. Exactly one
 * loader implementation must be packaged. Missing mods remain optional and callers retain their own fallbacks.</p>
 */
public final class RtgPlatform {

    public static Path getConfigDir() {

        return PinkPlatform.configDirectory();
    }

    public static Path getGameDir() {

        return Holder.SERVICE.getGameDir();
    }

    public static boolean isDevelopmentEnvironment() {

        return Holder.SERVICE.isDevelopmentEnvironment();
    }

    public static boolean isModLoaded(String id) {

        return Holder.SERVICE.isModLoaded(id);
    }

    public static Optional<PlatformServices.ModInfo> getModInfo(String id) {

        return Holder.SERVICE.getModInfo(id);
    }

    private static final class Holder {

        private static final PlatformServices SERVICE = load();

        private static PlatformServices load() {

            var providers = ServiceLoader.load(PlatformServices.class,
                PlatformServices.class.getClassLoader()).iterator();
            if (!providers.hasNext()) {
                throw new IllegalStateException("RTG requires a loader platform provider");
            }

            var service = providers.next();
            if (providers.hasNext()) {
                throw new IllegalStateException("Multiple RTG platform providers found");
            }

            return service;
        }
    }

    private RtgPlatform() {

    }
}
