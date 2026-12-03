package com.whichonespink.rtg.workbench.diagnostics;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Stores the next launch's profiling choice separately from world authoring settings.
 *
 * <p>The startup value is fixed before mixins load. Saving a new value takes effect after a
 * full restart. Only JDK classes are used here so early mixin loading doesn't initialize Minecraft.
 */
public final class PerformanceDiagnostics {

    private static final Path FILE = Path.of(System.getProperty("rtg.diagnostics.settings",
        "config/rtg/workbench/performance.properties")).toAbsolutePath();
    private static final boolean ENABLED = read(FILE);

    private PerformanceDiagnostics() {

    }

    public static boolean enabled() {

        return ENABLED;
    }

    public static boolean requested() {

        return read(FILE);
    }

    static boolean read(Path file) {

        Properties values = new Properties();
        if (!Files.isRegularFile(file)) {
            return false;
        }

        try (Reader reader = Files.newBufferedReader(file)) {
            values.load(reader);
            return Boolean.parseBoolean(values.getProperty("enabled", "false").trim());
        }
        catch (IOException | IllegalArgumentException exception) {
            return false;
        }
    }

    public static void save(boolean enabled) throws IOException {

        Files.createDirectories(FILE.getParent());
        Path temporary = Files.createTempFile(FILE.getParent(), "performance-", ".tmp");
        try {
            Properties values = new Properties();
            values.setProperty("enabled", Boolean.toString(enabled));
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                values.store(writer, "Workbench performance diagnostics. Requires restart.");
            }

            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }
}
