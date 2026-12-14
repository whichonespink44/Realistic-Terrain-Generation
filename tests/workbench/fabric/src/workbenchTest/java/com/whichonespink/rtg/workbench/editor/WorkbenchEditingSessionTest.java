package com.whichonespink.rtg.workbench.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;

import com.google.gson.Gson;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;

/**
 * Checks authoring draft loading, saving and recovery with a controlled clock and writer.
 *
 * <p>Fixtures verify autosave timing, failed-write retries, unreadable settings protection and
 * child-editor reloads. Preset and preference checks protect unrelated authoring groups and saved
 * section names. No screen or running world is required.</p>
 */
public final class WorkbenchEditingSessionTest {

    public static void run() throws Exception {

        sections();
        preferences();
        saving();
        loading();
        clearingErrors();
        presets();
    }

    private static void sections() {

        List<String> names = List.of("WORLD", "BIOME_MAP", "TERRAIN", "SIMPLEX", "MOUNTAINS", "GLOBAL_COLOURS",
            "TREE_NURSERY", "PLACEMENT", "SURFACE", "COLOURS", "DECORATIONS", "INHERITED",
            "DEPOSITS", "TREES", "FLORA", "FAUNA",
            "OTHER", "TOOLS", "WAYPOINTS");
        check(Arrays.stream(WorkbenchSection.values()).map(Enum::name).toList().equals(names),
            "Section names retain legacy IDs and include the catalogue and defaults review");
        for (String name : names) {
            WorkbenchSection section = WorkbenchSection.valueOf(name);
            WorkbenchSection expected = List.of("TREES", "FLORA", "OTHER").contains(name)
                ? WorkbenchSection.DECORATIONS : section;
            check(section.editorSection() == expected, "Legacy section fallback: " + name);
        }

        check(WorkbenchSection.MOUNTAINS.label.equals("Surface defaults"),
            "Saved name and visible label stay distinct");
    }

    private static void preferences() throws Exception {

        var loader = FabricLoader.getInstance();
        var field = loader.getClass().getDeclaredField("configDir");
        field.setAccessible(true);
        Object previous = field.get(loader);
        Path config = Path.of("build", "workbench-session-test", "config").toAbsolutePath();
        Path view = config.resolve("rtg/workbench/view.json");
        Files.createDirectories(view.getParent());
        field.set(loader, config);
        try {
            Files.writeString(view, "{\"selectedBiome\":\"minecraft:plains\",\"selectedSection\":\"REMOVED\","
                + "\"colourTab\":2,\"waypointPages\":{\"42\":3}}");
            var recovered = WorkbenchPreferences.read();
            check(recovered.selectedSection().equals("MOUNTAINS")
                && recovered.selectedBiome().equals("minecraft:plains"), "Unknown section keeps biome and falls back");
            check(recovered.recipeVariants().isEmpty(), "Older preferences have no variant selections");
            WorkbenchPreferences.saveRecipeVariant("minecraft:forest", "rtg:young");
            WorkbenchPreferences.saveRecipeVariant("minecraft:birch_forest", "rtg:birch");
            WorkbenchPreferences.save("forest", WorkbenchSection.DECORATIONS);
            WorkbenchPreferences.saveColourTab(2);
            WorkbenchPreferences.saveWaypointPage(42, 3);
            recovered = WorkbenchPreferences.read();
            check(recovered.recipeVariants().get("minecraft:forest").equals("rtg:young")
                    && recovered.recipeVariants().get("minecraft:birch_forest").equals("rtg:birch"),
                "Per-biome variants survive unrelated preference writes");
            for (WorkbenchSection section : WorkbenchSection.values()) {
                var state = new WorkbenchPreferences.State(recovered.selectedBiome(), section.name(),
                    recovered.colourTab(), recovered.waypointPages(), recovered.recipeVariants());
                Files.writeString(view, new Gson().toJson(state));
                var saved = WorkbenchPreferences.read();
                check(saved.selectedSection().equals(section.name()), "Section survives preference round trip");
                check(saved.colourTab() == 2 && saved.waypointPages().get("42") == 3,
                    "Preference decoding preserves unrelated fields");
            }
        }
        finally {
            field.set(loader, previous);
        }
    }

    private static void saving() {

        Fixture fixture = new Fixture();
        WorkbenchEditingSession session = fixture.session();
        session.load(fixture);
        check(!session.needsLoad() && !session.dirty() && session.readable(), "Initial load");
        session.edit(GenerationSettings.completePreset().withElevation(.1));
        fixture.now = 700_000_000L;
        session.autosave();
        check(fixture.writes == 0, "Exact delay boundary doesn't save");
        fixture.now++;
        fixture.failWrite = true;
        session.autosave();
        check(fixture.writes == 1 && session.dirty(), "Failed save retains dirty draft");
        check(session.error().equals("Save failed: disk unavailable"), "Save failure message");
        fixture.now += 700_000_000L;
        session.autosave();
        check(fixture.writes == 1, "Failed save retry is delayed");
        fixture.now++;
        fixture.failWrite = false;
        session.autosave();
        check(fixture.writes == 2 && !session.dirty() && session.error().isEmpty(), "Retry succeeds");
        check(fixture.saved == session.draft() && fixture.savedSeed == 42, "Writer receives current draft and seed");
        check(session.applied() == fixture.applied && !session.draft().equals(session.applied()),
            "Saving doesn't change the applied snapshot");
        session.save();
        check(fixture.writes == 2, "Clean save doesn't write");
        session.edit(GenerationSettings.completePreset());
        fixture.now += 600_000_000L;
        session.edit(GenerationSettings.completePreset().withElevation(.1));
        fixture.now += 600_000_000L;
        session.autosave();
        check(fixture.writes == 2, "A later edit restarts the delay");
        session.error("An earlier message");
        check(session.save() && session.error().isEmpty(), "Explicit save clears error");
        session.returning();
        check(session.needsLoad(), "Child-screen return requests reload");
        fixture.draft = GenerationSettings.completePreset().withFactor(1.2);
        session.load(fixture);
        check(session.draft() == fixture.draft && !session.needsLoad(), "Return reloads saved draft");
    }

    private static void loading() {

        Fixture fixture = new Fixture();
        WorkbenchEditingSession session = fixture.session();
        fixture.failRead = true;
        session.load(fixture);
        check(!session.readable() && session.error().equals("read unavailable"), "Read failure disables saving");
        check(session.draft().equals(GenerationSettings.completePreset()) && session.applied().equals(session.draft()),
            "Unreadable settings use display defaults");
        session.edit(GenerationSettings.completePreset().withElevation(.1));
        check(!session.save() && fixture.writes == 0, "Display defaults never overwrite unreadable settings");
        fixture.now = 800_000_000L;
        session.autosave();
        check(fixture.writes == 0 && session.dirty(), "Autosave retains unreadable dirty draft");
    }

    private static void clearingErrors() {

        Fixture fixture = new Fixture();
        WorkbenchEditingSession session = fixture.session();
        session.load(fixture);
        session.error("Could not save Workbench view: disk unavailable");
        session.error(null);
        check(session.error().isEmpty(), "Clearing a recovered view error is safe for rendering");
        check(session.draft() == fixture.draft && !session.dirty() && fixture.writes == 0,
            "Clearing an error doesn't edit or save authoring settings");
        session.error("Another error");
        session.error("");
        check(session.error().isEmpty(), "Empty text also clears the error");
        session.load(new WorkbenchEditingSession.Source() {
            public long seed() throws Exception {

                throw new IOException();
            }

            public GenerationSettings draft(long seed) {

                return fixture.draft;
            }

            public GenerationSettings applied() {

                return fixture.applied;
            }
        });
        check(!session.readable() && session.error().isEmpty() && !session.save(),
            "A message-less load failure remains unwritable and safe to render");
    }

    private static void presets() {

        Fixture fixture = new Fixture();
        fixture.draft = GenerationSettings.completePreset();
        WorkbenchEditingSession session = fixture.session();
        session.load(fixture);
        GenerationSettings before = session.draft();
        GenerationSettings preset = GenerationSettings.completePreset().withElevation(.1);
        session.preset(preset);
        GenerationSettings expected = preset.withSurface(before.surface()).withMountain(before.mountain())
            .withColours(before.colours()).withDecorations(before.decorations()).withWorld(before.world());
        check(session.draft().equals(expected) && session.dirty(), "Preset retains all five authored setting groups");
        check(session.applied() == fixture.applied, "Preset doesn't change applied settings");
        check(session.draft().surface() == before.surface() && session.draft().mountain() == before.mountain()
            && session.draft().colours() == before.colours() && session.draft().decorations() == before.decorations()
            && session.draft().world() == before.world(), "Preset retains the original authored objects");
    }

    private static final class Fixture implements LongSupplier, WorkbenchEditingSession.DraftWriter,
        WorkbenchEditingSession.Source {

        long now, savedSeed;
        int writes;
        boolean failWrite, failRead;
        GenerationSettings draft = GenerationSettings.completePreset();
        GenerationSettings applied = GenerationSettings.completePreset();
        GenerationSettings saved;

        WorkbenchEditingSession session() {

            return new WorkbenchEditingSession(this, this);
        }

        @Override
        public long getAsLong() {

            return now;
        }

        @Override
        public void save(long seed, GenerationSettings value) throws IOException {

            writes++;
            if (failWrite) {
                throw new IOException("disk unavailable");
            }

            savedSeed = seed;
            saved = value;
        }

        @Override
        public long seed() {

            return 42;
        }

        @Override
        public GenerationSettings draft(long seed) throws IOException {

            if (failRead) {
                throw new IOException("read unavailable");
            }

            return draft;
        }

        @Override
        public GenerationSettings applied() {

            return applied;
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
