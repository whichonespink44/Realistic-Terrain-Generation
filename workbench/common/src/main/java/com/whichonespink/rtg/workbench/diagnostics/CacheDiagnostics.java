package com.whichonespink.rtg.workbench.diagnostics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import jdk.jfr.FlightRecorder;
import jdk.jfr.RecordingState;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Collects surface-biome and horizontal-density cache counters during JFR recordings.
 *
 * <p>Diagnostic mixins update per-thread counters belonging to the current session.
 * Server ticks detect recording changes, report running totals and write a final JSON report
 * when recording ends or the server stops. Snapshots read live counters without pausing workers.</p>
 */
public final class CacheDiagnostics {

    public static volatile Session current;
    private static final ThreadLocal<Counts> LOCAL = new ThreadLocal<>();

    public static final class Counts {

        final Session owner;
        public volatile long surfaceQueries, surfaceMisses, surfaceReplacements, surfaceResets, densityQueries, densityMisses;

        Counts(Session owner) {

            this.owner = owner;
        }
    }

    public static final class Session {

        final long started = System.currentTimeMillis();
        final ConcurrentLinkedQueue<Counts> workers = new ConcurrentLinkedQueue<>();

        public long[] snapshot() {

            long[] n = new long[6];
            for (var c : workers) {
                n[0] += c.surfaceQueries;
                n[1] += c.surfaceMisses;
                n[2] += c.surfaceReplacements;
                n[3] += c.surfaceResets;
                n[4] += c.densityQueries;
                n[5] += c.densityMisses;
            }

            return n;
        }
    }

    public static Counts counts() {

        var session = current;
        if (session == null) {
            return null;
        }

        var c = LOCAL.get();
        if (c == null || c.owner != session) {
            c = new Counts(session);
            session.workers.add(c);
            LOCAL.set(c);
        }

        return c;
    }

    public static Session begin() {

        return current = new Session();
    }

    public static void end() {

        current = null;
    }

    private static void report(Session s, String phase) {

        var n = s.snapshot();
        if (!phase.equals("running")) {
            try {
                var data = new JsonObject();
                data.addProperty("startedEpochMillis", s.started);
                data.addProperty("endedEpochMillis", System.currentTimeMillis());
                data.addProperty("phase", phase);
                String[] names = {"surfaceQueries", "surfaceMisses", "surfaceReplacements", "surfaceContextResets", "densityQueries", "densityMisses"};
                for (int i = 0; i < names.length; i++) {
                    data.addProperty(names[i], n[i]);
                }

                var directory = Path.of("debug");
                Files.createDirectories(directory);
                Files.writeString(directory.resolve("rtg-cache-audit-" + s.started + ".json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(data));
            }
            catch (IOException e) {
                Rtg.LOGGER.warn("Could not save authoring cache audit", e);
            }
        }

        Rtg.LOGGER.info(
            "RTG_CACHE_AUDIT {} surface_queries={} surface_misses={} surface_replacements={} surface_context_resets={} density_queries={} density_misses={}",
            phase, n[0], n[1], n[2], n[3], n[4], n[5]);
    }

    public static void register(WorkbenchServerHooks hooks) {

        if (!PerformanceDiagnostics.enabled()) {
            return;
        }

        hooks.endTick(CacheDiagnostics::tick);
        hooks.stopping(CacheDiagnostics::stopping);
    }

    private static void tick(MinecraftServer server) {

        if (server.getTickCount() % 20 != 0) {
            return;
        }

        boolean recording = FlightRecorder.isInitialized() && FlightRecorder.getFlightRecorder().getRecordings().stream().anyMatch(
            r -> r.getState() == RecordingState.RUNNING);
        if (recording && current == null) {
            begin();
            Rtg.LOGGER.info("RTG_CACHE_AUDIT started");
        }
        else if (!recording && current != null) {
            var done = current;
            end();
            report(done, "finished");
        }
        else if (recording && server.getTickCount() % 600 == 0) {
            report(current, "running");
        }
    }

    private static void stopping(MinecraftServer server) {

        if (current != null) {
            var done = current;
            end();
            report(done, "server_stop");
        }
    }
}
