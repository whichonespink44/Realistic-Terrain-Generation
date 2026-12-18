package com.whichonespink.rtg.generation;

import java.nio.file.Path;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.config.TerrainPreparation;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * The active server keeps its mode until the next world load.
 */
public final class TerrainPreparationRuntime {

    private static volatile TerrainPreparation active = TerrainPreparation.AGGRESSIVE;

    private TerrainPreparationRuntime() {

    }

    public static Path path() {

        return RtgPlatform.getConfigDir().resolve("rtg/performance.json5");
    }

    static void start(MinecraftServer server) {

        var loaded = TerrainPreparation.load(path());
        for (String warning : loaded.warnings()) {
            Rtg.LOGGER.warn(warning);
        }

        active = loaded.settings();
        Rtg.LOGGER.info("RTG terrain preparation: {}", active.label());
    }

    public static TerrainPreparation active() {

        return active;
    }
}
