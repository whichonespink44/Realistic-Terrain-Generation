package com.whichonespink.rtg.config.edit;

import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Connects one ConfigEditDraft to an existing config file.
 *
 * <p>Saving rereads the file, merges external changes and uses ConfigFileSnapshot for guarded replacement.
 * The draft stays dirty if merging or writing fails. Discard also rereads the file, so it adopts the current
 * saved values rather than the values from when editing began. ConfigEditingSession coordinates multiple files.
 */
public final class ConfigEditFile {

    private final Path path;
    private final ConfigEditDraft draft;

    private ConfigEditFile(Path path, Json5Document original) {

        this.path = path;
        draft = new ConfigEditDraft(original);
    }

    public static ConfigEditFile open(Path path) throws IOException {

        ConfigFileSnapshot snapshot = ConfigFileSnapshot.read(path);
        return new ConfigEditFile(snapshot.path(), document(snapshot));
    }

    public ConfigEditDraft draft() {

        return draft;
    }

    public SaveResult save() throws IOException {

        ConfigFileSnapshot snapshot = ConfigFileSnapshot.read(path);
        ConfigEditDraft.Merge merge = draft.prepare(document(snapshot));
        if (!merge.canSave()) {
            return new SaveResult(false, merge.conflicts());
        }

        // Keep the draft dirty until the guarded replacement has succeeded.
        boolean written = snapshot.saveValidated(merge.document().text());
        draft.acceptSaved(merge.document());
        return new SaveResult(written, List.of());
    }

    public void discard() throws IOException {

        draft.acceptSaved(document(ConfigFileSnapshot.read(path)));
    }

    private static Json5Document document(ConfigFileSnapshot snapshot) throws IOException {

        if (!snapshot.exists()) {
            throw new IOException("Configuration file is missing: " + snapshot.path());
        }

        return Json5Document.parse(snapshot.text());
    }

    public record SaveResult(boolean written, List<List<String>> conflicts) {

        public SaveResult {

            conflicts = List.copyOf(conflicts);
        }

        public boolean successful() {

            return conflicts.isEmpty();
        }
    }
}
