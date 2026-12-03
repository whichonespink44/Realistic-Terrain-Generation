package com.whichonespink.rtg.config;

import java.util.List;

/**
 * Returns effective settings together with the warnings and write status from loading their file.
 * The warning list is copied so later validation can't change an already returned result.
 *
 * <p>The written flag reports whether the loader wrote the config file. It doesn't mean every value
 * was valid, or that the settings have been installed into the running client or server.
 */
public record SettingsLoad<T>(T settings, List<String> warnings, boolean written) {

    public SettingsLoad {

        warnings = List.copyOf(warnings);
    }
}
