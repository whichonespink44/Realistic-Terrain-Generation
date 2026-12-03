package com.whichonespink.rtg.neoforge.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.neoforged.neoforge.client.event.lifecycle.ClientStoppedEvent;
import net.neoforged.neoforge.common.NeoForge;

import com.whichonespink.rtg.test.CheckReport;

/**
 * Records single-player milestones and confirms client shutdown for the isolated Gradle task.
 */
final class NeoForgeSingleplayerReport {

    private static CheckReport report;
    private static String active;
    private static boolean stopping;

    static void initialise() {

        if (!Boolean.getBoolean("rtg.test.isolatedSingleplayer")) {
            return;
        }

        try {
            report = new CheckReport("NeoForge single-player", Path.of(System.getProperty("rtg.test.report")),
                Path.of(System.getProperty("rtg.test.xml")), List.of("Startup", "Creation controls",
                "New world settings", "Commands", "Config editing", "Colour preview", "Resource reload",
                "Screenshot metadata", "Plain screenshot", "Disconnect cleanup", "Reopened world settings",
                "Reopened commands", "Final disconnect", "Shutdown"));
            begin("Startup");
            NeoForge.EVENT_BUS.addListener(NeoForgeSingleplayerReport::stopped);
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
            throw new IllegalStateException("Couldn't complete the single-player report", exception);
        }
    }

    static void failed(Throwable exception) {

        stopping = false;
        if (report != null) {
            report.failed(exception);
        }
    }

    private NeoForgeSingleplayerReport() {

    }
}
