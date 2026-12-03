package com.whichonespink.rtg.platform;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Supplies loader-owned paths and mod information without exposing loader types.
 *
 * <p>Config paths come from PinkLib. Registration, events and contributor discovery have separate lifecycles
 * and aren't part of this service.</p>
 */
public interface PlatformServices {

    Path getGameDir();

    boolean isDevelopmentEnvironment();

    boolean isModLoaded(String id);

    Optional<ModInfo> getModInfo(String id);

    /**
     * Display metadata for an installed mod, including its loader's friendly version string.
     */
    record ModInfo(String name, String version) {

    }
}
