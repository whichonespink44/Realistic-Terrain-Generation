package com.whichonespink.rtg.client;

import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.config.ClientSettings;
import com.whichonespink.rtg.platform.BuiltinPacks;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Loads startup client settings and registers the optional snow lighting resource pack.
 *
 * <p>The screenshot diagnostics flag and snow lighting choice are read during client initialization.
 * The lighting pack is registered as always enabled only when the fix is requested, so an old resource-pack
 * selection can't reactivate a disabled fix. Changing these startup choices requires a restart.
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
        if (!loaded.settings().snowLayerSmoothLightingFix()) {
            return;
        }

        // Only register when enabled: a previous selection cannot reactivate a disabled fix.
        if (!BuiltinPacks.requiredResourcePack(Rtg.id("snow_layer_smooth_lighting_fix"),
            Component.translatable("rtg.pack.snow_lighting"))) {
            throw new IllegalStateException("Missing bundled RTG snow lighting models");
        }
    }
}
