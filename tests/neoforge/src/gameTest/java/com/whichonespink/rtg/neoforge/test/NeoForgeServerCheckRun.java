package com.whichonespink.rtg.neoforge.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.test.CheckReport;

/**
 * Reports the isolated server checks and confirms their shutdown before Gradle accepts the run.
 * The interactive server fixture doesn't enable this lifecycle.
 */
final class NeoForgeServerCheckRun {

    private static CheckReport report;
    private static boolean active;
    private static boolean stopping;

    static void register() {

        if (!Boolean.getBoolean("rtg.test.isolatedServer")) {
            return;
        }

        try {
            var groups = new ArrayList<>(List.of("Startup", "Biome colour packets", "Discovery and packs",
                "Feature order and seed indexes", "Climate overrides", "Feature attachments and refresh"));
            if (Boolean.getBoolean("rtg.test.requireBop")) {
                groups.add("BOP integration");
            }

            groups.add("Chunk generation");
            groups.add("Shutdown");
            report = new CheckReport("NeoForge dedicated server",
                Path.of(System.getProperty("rtg.test.report")),
                Path.of(System.getProperty("rtg.test.xml")),
                groups);
            start("Startup");
            NeoForge.EVENT_BUS.addListener(NeoForgeServerCheckRun::stopped);
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static void start(String name) {

        if (report == null) {
            return;
        }

        try {
            if (active) {
                report.passed();
            }

            report.start(name);
            active = true;
        }
        catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static void shutdown(MinecraftServer server) {

        if (report == null) {
            return;
        }

        start("Shutdown");
        stopping = true;
        server.halt(false);
    }

    private static void stopped(ServerStoppedEvent event) {

        if (!stopping) {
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
            throw new IllegalStateException("Couldn't complete the server check report", exception);
        }
    }

    static void failed(Throwable exception) {

        stopping = false;
        if (report != null) {
            report.failed(exception);
        }
    }

    private NeoForgeServerCheckRun() {

    }
}
