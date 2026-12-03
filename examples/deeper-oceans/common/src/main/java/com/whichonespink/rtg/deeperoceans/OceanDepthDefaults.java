package com.whichonespink.rtg.deeperoceans;

import java.io.IOException;
import java.nio.file.Files;

import com.google.gson.JsonObject;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.pinklib.platform.PinkPlatform;

/**
 * Loads instance defaults only when creating a world or opening a fresh creation draft.
 */
public final class OceanDepthDefaults {

    public static OceanDepthSettings load() {

        var path = PinkPlatform.configDirectory().resolve("rtg-deeper-oceans.json");
        var file = new JsonDocumentFile<JsonObject>(JsonObject.class, 65536);
        try {
            if (Files.exists(path)) {
                return OceanDepthSettings.read(file.read(path));
            }

            var settings = OceanDepthSettings.defaults();
            Files.createDirectories(path.getParent());
            file.write(path, settings.json());
            return settings;
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot read Deeper Oceans creation defaults", exception);
        }
    }

    private OceanDepthDefaults() {

    }
}
