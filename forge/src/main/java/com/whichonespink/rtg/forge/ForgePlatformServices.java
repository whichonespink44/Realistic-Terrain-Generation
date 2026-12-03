package com.whichonespink.rtg.forge;

import java.nio.file.Path;
import java.util.Optional;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;

import com.whichonespink.rtg.platform.PlatformServices;

/**
 * Reads Forge's paths and installed-mod metadata without retaining world state.
 */
public final class ForgePlatformServices implements PlatformServices {

    @Override
    public Path getGameDir() {

        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public boolean isDevelopmentEnvironment() {

        return !FMLLoader.isProduction();
    }

    @Override
    public boolean isModLoaded(String id) {

        return ModList.isLoaded(id);
    }

    @Override
    public Optional<ModInfo> getModInfo(String id) {

        var container = ModList.getModContainerById(id);
        if (container.isEmpty()) {
            return Optional.empty();
        }

        var info = container.get().getModInfo();
        return Optional.of(new ModInfo(info.getDisplayName(), info.getVersion().toString()));
    }
}
