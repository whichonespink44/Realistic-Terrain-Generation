package com.whichonespink.rtg.client;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.config.ClientSettings;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Loads client settings at startup. Changes require a restart.
 */
public final class RtgClient {

    public static boolean embedScreenshotDebugData = false;

    public static void initialize() {

        var path = RtgPlatform.getConfigDir().resolve("rtg/client.json5");
        var loaded = ClientSettings.load(path);
        for (String warning : loaded.warnings()) {
            Rtg.LOGGER.warn(warning);
        }

        embedScreenshotDebugData = loaded.settings().embedScreenshotDebugData();
        SnowLighting.enabled = loaded.settings().snowLayerSmoothLightingFix();
    }
}
