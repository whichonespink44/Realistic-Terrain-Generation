package com.whichonespink.rtg.workbench.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.platform.RtgPlatform;

record EditorPreferences(int navigation, int details, Set<String> collapsed,
                         Map<String, Integer> scrolls, Map<String, Boolean> targets, Map<String, String> inspectors) {

    private static final JsonDocumentFile<EditorPreferences> FILE = new JsonDocumentFile<>(EditorPreferences.class,
        262144);

    private static Path path() {

        return RtgPlatform.getConfigDir().resolve("rtg/workbench/layout.json");
    }

    static EditorPreferences read() {

        try {
            if (Files.isRegularFile(path())) {
                var saved = FILE.read(path());
                return new EditorPreferences(saved.navigation, saved.details, Set.copyOf(saved.collapsed),
                    Map.copyOf(saved.scrolls), Map.copyOf(saved.targets), Map.copyOf(saved.inspectors));
            }
        }
        catch (IOException | RuntimeException invalid) {
            Rtg.LOGGER.warn("Could not load Workbench layout", invalid);
        }

        return new EditorPreferences(0, 0, Set.of(), Map.of(), Map.of(), Map.of());
    }

    private static <T> Map<String, T> bounded(Map<String, T> entries) {

        var result = new LinkedHashMap<String, T>();
        for (var entry : entries.entrySet()) {
            if (entry.getKey().length() <= 512) {
                result.put(entry.getKey(), entry.getValue());
                if (result.size() > 96) {
                    result.pollFirstEntry();
                }
            }
        }

        return result;
    }

    void save() {

        try {
            Files.createDirectories(path().getParent());
            FILE.write(path(), new EditorPreferences(navigation, details, collapsed,
                bounded(scrolls), bounded(targets), bounded(inspectors)));
        }
        catch (IOException | RuntimeException failure) {
            Rtg.LOGGER.warn("Could not save Workbench layout", failure);
        }
    }
}
