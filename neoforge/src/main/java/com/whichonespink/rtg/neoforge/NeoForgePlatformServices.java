package com.whichonespink.rtg.neoforge;

import java.nio.file.Path;
import java.util.Optional;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;

import com.whichonespink.rtg.platform.PlatformServices;

/**
 * Reads NeoForge's paths and installed-mod metadata without retaining world state.
 */
public final class NeoForgePlatformServices implements PlatformServices {

    @Override
    public Path getGameDir() {

        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public boolean isDevelopmentEnvironment() {

        return !FMLLoader.getCurrent().isProduction();
    }

    @Override
    public boolean isModLoaded(String id) {

        return ModList.get().isLoaded(id);
    }

    @Override
    public Optional<ModInfo> getModInfo(String id) {

        var container = ModList.get().getModContainerById(id);
        if (container.isEmpty()) {
            return Optional.empty();
        }

        var info = container.get().getModInfo();
        return Optional.of(new ModInfo(info.getDisplayName(), info.getVersion().toString()));
    }
}
