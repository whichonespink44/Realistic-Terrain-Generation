package com.whichonespink.rtg.workbench.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Checks checkout recognition and mirror destinations without writing authoring settings.
 */
public final class WorkbenchSettingsMirrorTest {

    public static void run() throws IOException {

        Path fixtures = Path.of("build", "workbench-mirror-test").toAbsolutePath();
        Files.createDirectories(fixtures);
        Path project = Files.createTempDirectory(fixtures, "checkout-");
        Path normal = project.resolve("run");
        check(WorkbenchSettingsMirror.mirrorRoot(normal) == null, "Packaged run directory isn't a checkout");
        Files.writeString(project.resolve("build.gradle"), "");
        check(WorkbenchSettingsMirror.mirrorRoot(normal) == null, "Root build alone isn't a Workbench checkout");
        Files.createDirectories(project.resolve("workbench/common"));
        Files.writeString(project.resolve("workbench/common/build.gradle"), "");
        check(!Files.exists(project.resolve("src/workbench")), "Fixture has only the new module layout");
        check(WorkbenchSettingsMirror.mirrorRoot(normal).equals(project.resolve("workbench-settings")),
            "Normal authoring profile retains its destination");
        check(WorkbenchSettingsMirror.mirrorRoot(project.resolve("run-bop"))
            .equals(project.resolve("workbench-settings/profiles/bop")), "BOP keeps its separate destination");
        for (String name : List.of("run-runtime", "run-server", "run-neoforge", "smokeClient", "client")) {
            check(WorkbenchSettingsMirror.mirrorRoot(project.resolve(name)) == null,
                "Unapproved profile cannot mirror: " + name);
        }

        for (String name : List.of("run-fabric-workbench", "run-neoforge-workbench", "run-forge-workbench")) {
            check(WorkbenchSettingsMirror.mirrorRoot(project.resolve(name))
                .equals(project.resolve("workbench-settings/profiles/" + name)), "Loader mirror: " + name);
        }

        Path source = project.resolve("view.json");
        Files.writeString(source, "{\"z\":1,\"a\":[3,2]}");
        Path mirror = WorkbenchSettingsMirror.mirrorRoot(normal);
        WorkbenchSettingsMirror.copy(source, mirror, Path.of("view.json"));
        String output = Files.readString(mirror.resolve("view.json"));
        check(output.indexOf("\"a\"") < output.indexOf("\"z\""), "Mirror still sorts object keys");
        for (String name : List.of("../view.json", "offline-reset.json", "terrain/not-a-seed.json")) {
            try {
                WorkbenchSettingsMirror.copy(source, mirror, Path.of(name));
                throw new AssertionError("Unexpected mirror path accepted: " + name);
            }
            catch (IOException expected) {
                check(expected.getMessage().startsWith("Not a mirrorable"), "Mirror filename guard retained");
            }
        }
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }

    private WorkbenchSettingsMirrorTest() {

    }
}
