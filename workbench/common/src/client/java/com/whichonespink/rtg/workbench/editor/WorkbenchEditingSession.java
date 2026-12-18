package com.whichonespink.rtg.workbench.editor;

import java.util.function.LongSupplier;

import net.minecraft.client.server.IntegratedServer;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;

/**
 * Shares unapplied edits between editor screens without writing source files.
 *
 * <p>The in-memory store retains changes during child-screen navigation. Apply owns source writes
 * and world reloads. Failed reads prevent fallback values from being saved.</p>
 */
public final class WorkbenchEditingSession {

    private static final long AUTOSAVE_DELAY = 700_000_000L;
    private final LongSupplier clock;
    private final DraftWriter writer;
    private GenerationSettings draft, applied;
    private long seed, lastEdit;
    private boolean dirty, readable = true, returning;
    private String error = "";

    public interface DraftWriter {

        void save(long seed, GenerationSettings settings) throws Exception;
    }

    public interface Source {

        long seed() throws Exception;

        GenerationSettings draft(long seed) throws Exception;

        GenerationSettings applied() throws Exception;
    }

    public WorkbenchEditingSession() {

        this(System::nanoTime, GenerationSettingsStore::save);
    }

    public WorkbenchEditingSession(LongSupplier clock, DraftWriter writer) {

        this.clock = clock;
        this.writer = writer;
    }

    public boolean needsLoad() {

        return draft == null || returning;
    }

    public void load(IntegratedServer server) {

        load(new Source() {
            @Override
            public long seed() {

                if (!WorkbenchWorldAccess.supported(server)) {
                    throw new IllegalStateException("Open an RTG development world first");
                }

                return server.overworld().getSeed();
            }

            @Override
            public GenerationSettings draft(long seed) throws Exception {

                return GenerationSettingsStore.read(seed, server);
            }

            @Override
            public GenerationSettings applied() throws Exception {

                return WorldSettingsSnapshot.applied(server);
            }
        });
    }

    public void load(Source source) {

        try {
            seed = source.seed();
            draft = source.draft(seed);
            applied = source.applied();
            returning = false;
        }
        catch (Exception e) {
            error(e.getMessage());
            readable = false;
            draft = applied = GenerationSettings.completePreset();
        }
    }

    public void edit(GenerationSettings value) {

        draft = value;
        dirty = true;
        lastEdit = clock.getAsLong();
    }

    public void preset(GenerationSettings value) {

        edit(value.withSurface(draft.surface()).withColours(
            draft.colours()).withDecorations(draft.decorations()).withRegions(draft.regions()).withWorld(
            draft.world()));
    }

    public boolean save() {

        if (!readable) {
            return false;
        }

        try {
            if (dirty) {
                writer.save(seed, draft);
                dirty = false;
            }

            error = "";
            return true;
        }
        catch (Exception e) {
            error = "Save failed: " + e.getMessage();
            return false;
        }
    }

    public void autosave() {

        if (dirty && clock.getAsLong() - lastEdit > AUTOSAVE_DELAY) {
            save();
            lastEdit = clock.getAsLong();
        }
    }

    public void returning() {

        returning = true;
    }

    public GenerationSettings draft() {

        return draft;
    }

    public GenerationSettings applied() {

        return applied;
    }

    public long seed() {

        return seed;
    }

    public boolean dirty() {

        return dirty;
    }

    public boolean readable() {

        return readable;
    }

    public String error() {

        return error;
    }

    public void error(String value) {

        error = value == null ? "" : value;
    }
}
