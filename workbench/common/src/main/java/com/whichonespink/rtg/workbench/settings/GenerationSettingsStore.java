package com.whichonespink.rtg.workbench.settings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import com.google.gson.Gson;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.promotion.DefaultsPromotion;

/**
 * Keeps unapplied edits in memory and writes source defaults only on explicit Apply.
 */
public final class GenerationSettingsStore {

    private static final JsonDocumentFile<GenerationSettings> FILE = new JsonDocumentFile<>(GenerationSettings.class,
        8 * 1024 * 1024);
    private static final Gson JSON = new Gson();
    private static final Map<Long, EditingState> EDITS = new HashMap<>();

    private static final class EditingState {

        private final Path project;
        private GenerationSettings baseline;
        private GenerationSettings current;

        private EditingState(Path project, GenerationSettings baseline) {

            this.project = project;
            this.baseline = baseline;
            current = baseline;
        }
    }

    public static GenerationSettings source(Path project) throws IOException {

        return FILE.read(project.resolve("common/src/main/resources/data/rtg/baseline_v1/approved_settings.json"));
    }

    public static synchronized GenerationSettings open(long seed, Path project) throws IOException {

        EditingState state = EDITS.get(seed);
        if (state == null) {
            state = new EditingState(DefaultsPromotion.project(project), source(project));
            EDITS.put(seed, state);
        }

        return state.current;
    }

    public static Path project() throws IOException {

        String fixture = System.getProperty("rtg.workbench.sourceRoot");
        if (fixture != null) {
            return DefaultsPromotion.project(Path.of(fixture));
        }

        if (Boolean.getBoolean("rtg.test.workbenchInWorld")) {
            throw new IOException("In-world tests require an isolated source fixture");
        }

        return DefaultsPromotion.project(RtgPlatform.getGameDir());
    }

    public static synchronized void discardIfClean(long seed) {

        EditingState state = EDITS.get(seed);
        if (state != null && !changed(seed, state.current)) {
            EDITS.remove(seed);
        }
    }

    public static GenerationSettings read(long seed) throws IOException {

        return open(seed, project());
    }

    public static GenerationSettings read(long seed, Path root) throws IOException {

        return read(seed);
    }

    public static GenerationSettings read(long seed, MinecraftServer server) throws IOException {

        return read(seed);
    }

    public static synchronized void save(long seed, GenerationSettings value) throws IOException {

        if (!EDITS.containsKey(seed)) {
            read(seed);
        }

        EDITS.get(seed).current = value;
    }

    public static synchronized GenerationSettings baseline(long seed) {

        var state = EDITS.get(seed);
        return state == null ? null : state.baseline;
    }

    public static synchronized boolean changed(long seed, GenerationSettings value) {

        EditingState state = EDITS.get(seed);
        return state != null && !JSON.toJsonTree(state.baseline).equals(JSON.toJsonTree(value));
    }

    public static synchronized void discard(long seed) {

        EDITS.remove(seed);
    }

    public static synchronized DefaultsPromotion.Result apply(long seed, GenerationSettings value) throws IOException {

        if (!EDITS.containsKey(seed)) {
            read(seed);
        }

        EditingState state = EDITS.get(seed);
        var review = DefaultsPromotion.review(state.project, value);
        GenerationSettings disk = JSON.fromJson(review.baseline(), GenerationSettings.class);
        if (!JSON.toJsonTree(state.baseline).equals(JSON.toJsonTree(disk))) {
            throw new IOException(
                "Source defaults changed outside Workbench. Discard edits and reopen before applying.");
        }

        var selections = new LinkedHashSet<>(DefaultsPromotion.changedSelections(review));
        for (var missing : review.missingEntries()) {
            selections.add(missing.id());
        }

        var result = DefaultsPromotion.promote(review, selections, value);
        state.baseline = source(state.project);
        state.current = state.baseline;
        return result;
    }

    public static GenerationSettings applied(Path root) throws IOException {

        return WorldSettingsSnapshot.applied(root);
    }
}
