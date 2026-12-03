package com.whichonespink.rtg.workbench.neoforge.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.neoforged.neoforge.client.event.lifecycle.ClientStoppedEvent;
import net.neoforged.neoforge.common.NeoForge;

import com.whichonespink.rtg.test.CheckReport;

/**
 * Records Workbench client milestones and confirms client shutdown for the isolated Gradle task.
 */
final class WorkbenchClientCheckRun {

    private static CheckReport report;
    private static String active;
    private static boolean stopping;

    static void initialise() {

        if (!Boolean.getBoolean("rtg.test.workbenchClient")) {
            return;
        }

        try {
            report = new CheckReport("Workbench NeoForge client", Path.of(System.getProperty("rtg.test.report")),
                Path.of(System.getProperty("rtg.test.xml")), List.of("Startup", "Panel key", "Commands and profiling", "Colour key",
                "Option recovery", "Recovery retry", "Idle cleanup", "Event forwarding", "Shutdown"));
            begin("Startup");
            NeoForge.EVENT_BUS.addListener(WorkbenchClientCheckRun::stopped);
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static void begin(String name) {

        if (report == null || name.equals(active)) {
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

    static void shutdown() {

        begin("Shutdown");
        stopping = true;
    }

    private static void stopped(ClientStoppedEvent event) {

        if (report == null || !stopping) {
            return;
        }

        try {
            report.passed();
            report.complete();
            Files.writeString(Path.of(System.getProperty("rtg.test.completion")),
                System.getProperty("rtg.test.invocation"));
        }
        catch (IOException | RuntimeException exception) {
            failed(exception);
            throw new IllegalStateException("Couldn't complete the Workbench client report", exception);
        }
    }

    static void failed(Throwable exception) {

        stopping = false;
        if (report != null) {
            report.failed(exception);
        }
    }

    private WorkbenchClientCheckRun() {

    }
}
