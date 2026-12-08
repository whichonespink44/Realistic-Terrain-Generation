package com.whichonespink.rtg.workbench.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonParseException;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Remembers editor navigation independently of generation settings.
 *
 * <p>The selected biome, editor section and colour tab are shared across worlds in the
 * current run profile. Waypoint pages are remembered by seed. Reads validate saved choices
 * and fall back to defaults when a section or preference is no longer usable.</p>
 */
public final class WorkbenchPreferences {

    public record State(String selectedBiome, String selectedSection, int colourTab,
                        Map<String, Integer> waypointPages, Map<String, String> recipeVariants) {

    }

    private static final JsonDocumentFile<State> FILE = new JsonDocumentFile<>(State.class, 65536);

    private static Path path() {

        return RtgPlatform.getConfigDir().resolve("rtg/workbench/view.json");
    }

    public static State read() {

        String biome = "forest";
        int colourTab = 0;
        var pages = new LinkedHashMap<String, Integer>();
        var variants = new LinkedHashMap<String, String>();
        String section = WorkbenchSection.MOUNTAINS.name();
        try {
            if (Files.exists(path())) {
                State saved = FILE.read(path());
                colourTab = Math.clamp(saved.colourTab(), 0, 3);
                if (saved.recipeVariants() != null) {
                    for (var entry : saved.recipeVariants().entrySet()) {
                        if (variants.size() == 128) {
                            break;
                        }

                        if (entry.getKey().matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")
                            && entry.getValue() != null && entry.getValue().length() <= 256) {
                            variants.put(entry.getKey(), entry.getValue());
                        }
                    }
                }

                if (saved.waypointPages() != null) {
                    for (var entry : saved.waypointPages().entrySet()) {
                        if (pages.size() == 32) {
                            break;
                        }

                        if (entry.getKey().matches("-?[0-9]{1,19}") && entry.getValue() != null) {
                            pages.put(entry.getKey(), Math.clamp(entry.getValue(), 0, 255));
                        }
                    }
                }

                if (saved.selectedBiome() != null && (BiomeRelationships.defaults().group("catalogue").contains(
                    saved.selectedBiome())
                    || saved.selectedBiome().matches("[a-z0-9_.-]+:[a-z0-9_/.-]+"))) {
                    biome = saved.selectedBiome();
                }

                if (saved.selectedSection() != null) {
                    try {
                        section = WorkbenchSection.valueOf(saved.selectedSection()).name();
                    }
                    catch (IllegalArgumentException ignored) {

                        // A removed or renamed section falls back without losing the biome choice.
                    }
                }
            }
        }
        catch (IOException | JsonParseException e) {
            Rtg.LOGGER.warn("Could not read Workbench view preferences; using defaults", e);
        }

        return new State(biome, section, colourTab, pages, variants);
    }

    public static void save(String biome, WorkbenchSection section) throws IOException {

        Files.createDirectories(path().getParent());
        State current = read();
        FILE.write(path(),
            new State(biome, section.name(), current.colourTab(), current.waypointPages(), current.recipeVariants()));
        WorkbenchSettingsMirror.saved(path());
    }

    public static void saveWaypointPage(long seed, int page) throws IOException {

        State current = read();
        String key = Long.toString(seed);
        int bounded = Math.clamp(page, 0, 255);
        if (current.waypointPages().getOrDefault(key, 0) == bounded) {
            return;
        }

        var pages = new LinkedHashMap<>(current.waypointPages());
        pages.remove(key);
        if (pages.size() >= 32) {
            pages.remove(pages.keySet().iterator().next());
        }

        pages.put(key, bounded);
        Files.createDirectories(path().getParent());
        FILE.write(path(), new State(current.selectedBiome(), current.selectedSection(), current.colourTab(), pages,
            current.recipeVariants()));
        WorkbenchSettingsMirror.saved(path());
    }

    public static void saveRecipeVariant(String biome, String variant) throws IOException {

        State current = read();
        if (variant.equals(current.recipeVariants().get(biome))) {
            return;
        }

        var variants = new LinkedHashMap<>(current.recipeVariants());
        variants.remove(biome);
        if (variants.size() >= 128) {
            variants.remove(variants.keySet().iterator().next());
        }

        variants.put(biome, variant);
        Files.createDirectories(path().getParent());
        FILE.write(path(), new State(current.selectedBiome(), current.selectedSection(), current.colourTab(),
            current.waypointPages(), variants));
        WorkbenchSettingsMirror.saved(path());
    }

    public static void saveColourTab(int tab) throws IOException {

        State current = read();
        Files.createDirectories(path().getParent());
        FILE.write(path(), new State(current.selectedBiome(), current.selectedSection(), Math.clamp(tab, 0, 3),
            current.waypointPages(), current.recipeVariants()));
        WorkbenchSettingsMirror.saved(path());
    }
}
