package com.whichonespink.rtg.fabric;

import java.nio.file.Path;
import java.util.Optional;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.platform.PlatformServices;

/**
 * Reads Fabric's game directory, development flag and installed-mod metadata.
 *
 * <p>Values are read at the call site, just as direct loader lookups are. This adapter doesn't cache mod
 * availability or translate missing IDs into display names.</p>
 */
public final class FabricPlatformServices implements PlatformServices {

    @Override
    public Path getGameDir() {

        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public boolean isDevelopmentEnvironment() {

        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public boolean isModLoaded(String id) {

        return FabricLoader.getInstance().isModLoaded(id);
    }

    @Override
    public Optional<ModInfo> getModInfo(String id) {

        var container = FabricLoader.getInstance().getModContainer(id);
        if (container.isEmpty()) {
            return Optional.empty();
        }

        var metadata = container.get().getMetadata();
        return Optional.of(new ModInfo(metadata.getName(), metadata.getVersion().getFriendlyString()));
    }
}
