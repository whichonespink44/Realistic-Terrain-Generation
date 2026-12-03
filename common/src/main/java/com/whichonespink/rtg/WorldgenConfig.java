package com.whichonespink.rtg;

import com.whichonespink.rtg.config.WorldgenSettings;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Holds global world-creation and generation defaults loaded during RTG initialization.
 *
 * <p>WorldgenSettings handles file loading and validation. This class logs the returned warnings and exposes
 * the resulting defaults to startup and world-creation callers. Active generation uses its world snapshot.
 *
 * <p>This isn't a per-world authoring snapshot or a file watcher. Editing the saved config doesn't replace
 * the current settings until they're loaded again.
 */
public final class WorldgenConfig {

    private static WorldgenSettings current = WorldgenSettings.defaults();

    private WorldgenConfig() {

    }

    public static void load() {

        var path = RtgPlatform.getConfigDir().resolve("rtg/worldgen.json5");
        var loaded = WorldgenSettings.load(path);
        for (String warning : loaded.warnings()) {
            Rtg.LOGGER.warn(warning);
        }

        current = loaded.settings();
    }

    public static WorldgenSettings current() {

        return current;
    }
}
