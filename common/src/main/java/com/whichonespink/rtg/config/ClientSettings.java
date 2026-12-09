package com.whichonespink.rtg.config;

import com.whichonespink.rtg.config.json5.Json5Document;

import java.nio.file.Path;
import java.util.Map;

/**
 * Loads the local client's snow-lighting and screenshot-diagnostic options.
 * RtgClient reads these at startup. They don't control server-side terrain or feature placement.
 *
 * <p>ConfigValues performs strict boolean reads and returns warnings with the effective settings.
 * Invalid values use defaults in memory without replacing the original value in the file.
 */
public record ClientSettings(boolean snowLayerSmoothLightingFix, boolean embedScreenshotDebugData) {

    private static final Json5Document DEFAULTS = ConfigValues.defaults("""
        {
            snowLayerSmoothLightingFix: true,
            embedScreenshotDebugData: false,
        }
        """);
    private static final Map<String, String> HELP = Map.of("client", """
        RTG client settings. Restart Minecraft after changing these options.
        snowLayerSmoothLightingFix: removes partial snow shading artefacts while preserving smooth lighting. Default: true.
        embedScreenshotDebugData: embeds diagnostic information in supported local screenshots.
        This can include the world seed, coordinates and generation settings. Default: false.
        Enable it when helping test or investigate an issue, and check before sharing screenshots.
        Invalid values use defaults without replacing your text. Only real booleans are accepted.
        RTG maintains text inside marked help blocks; keep personal comments outside them.
        """.strip());

    public static SettingsLoad<ClientSettings> load(Path path) {

        var values = ConfigValues.load(path, DEFAULTS, HELP);
        var settings = new ClientSettings(values.bool("snowLayerSmoothLightingFix", true),
            values.bool("embedScreenshotDebugData", false));
        return values.result(settings);
    }
}
