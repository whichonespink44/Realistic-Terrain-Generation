package com.whichonespink.rtg.workbench.neoforge.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.whichonespink.rtg.test.CheckReport;

/**
 * Reports isolated Workbench server phases and confirms successful shutdown for Gradle.
 * Interactive fixtures don't enable this reporter.
 */
final class WorkbenchServerCheckRun {

    private static CheckReport report;
    private static String active;
    private static boolean failed;

    static void initialise() {

        if (!Boolean.getBoolean("rtg.test.workbenchServer")) {
            return;
        }

        try {
            report = new CheckReport("Workbench NeoForge server", Path.of(System.getProperty("rtg.test.report")),
                Path.of(System.getProperty("rtg.test.xml")), List.of("Startup", "Ticket and access guards",
                "Generation and pause", "Checkpoint restoration", "LAN pause", "Resume and cancel",
                "Cancelled restoration", "Stop and release", "Shutdown and map cleanup"));
            start("Startup");
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static void start(String name) {

        if (report == null || failed || name.equals(active)) {
            return;
        }

        try {
            if (active != null) {
                report.passed();
            }

            report.start(name);
            active = name;
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static void complete() {

        if (report == null || failed) {
            return;
        }

        try {
            report.passed();
            report.complete();
            Files.writeString(Path.of(System.getProperty("rtg.test.completion")),
                System.getProperty("rtg.test.invocation"));
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static boolean failed() {

        return failed;
    }

    static void failed(Throwable exception) {

        if (failed) {
            return;
        }

        failed = true;
        if (report != null) {
            report.failed(exception);
        }
    }

    private WorkbenchServerCheckRun() {

    }
}
