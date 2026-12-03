package com.whichonespink.rtg.workbench.nursery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.settings.WorkbenchSettingsMirror;

/**
 * Stores seed-based nursery drafts and the snapshot applied to a nursery world.
 *
 * <p>Saving a draft also updates the Workbench settings mirror. Installing settings into a world
 * clears its old specimen report so the next nursery run can rebuild it. Applied settings fall
 * back to the saved draft when the world doesn't yet have a snapshot.</p>
 */
public final class NurseryStore {

    private static final JsonDocumentFile<NurserySettings> FILE = new JsonDocumentFile<>(NurserySettings.class, 16384);

    private static Path path(long seed) {

        return RtgPlatform.getConfigDir().resolve("rtg/workbench/nursery/" + seed + ".json");
    }

    public static NurserySettings read(long seed) throws IOException {

        return Files.exists(path(seed)) ? FILE.read(path(seed)) : NurserySettings.defaults();
    }

    public static void save(long seed, NurserySettings value) throws IOException {

        FILE.write(path(seed), value);
        WorkbenchSettingsMirror.saved(path(seed));
    }

    public static NurserySettings applied(Path root, long seed) throws IOException {

        var p = root.resolve("rtg-workbench/nursery.json");
        return Files.exists(p) ? FILE.read(p) : read(seed);
    }

    public static void install(Path root, NurserySettings value) throws IOException {

        var dir = root.resolve("rtg-workbench");
        if (Files.isSymbolicLink(dir) || Files.isSymbolicLink(dir.resolve("nursery.json")) || Files.isSymbolicLink(
            dir.resolve("nursery-results.json"))) {
            throw new IOException("Linked nursery metadata is not supported");
        }

        FILE.write(dir.resolve("nursery.json"), value);
        Files.deleteIfExists(dir.resolve("nursery-results.json"));
    }

    private NurseryStore() {

    }
}
