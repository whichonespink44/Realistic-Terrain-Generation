package com.whichonespink.rtg.workbench.diagnostics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

import com.whichonespink.rtg.test.CheckReport;

/**
 * Checks restart-only preferences, mixin gating and automatic recordings in isolated launches.
 */
public final class PerformanceDiagnosticsTest {

    public static void main(String[] args) throws Exception {

        CheckReport report = new CheckReport("Workbench diagnostics",
            Path.of(System.getProperty("rtg.tests.html", "build/reports/workbench-diagnostics/index.html")),
            Path.of(System.getProperty("rtg.tests.xml", "build/test-results/workbench-diagnostics/TEST.xml")),
            List.of("Settings fixture setup", "Startup choice and mixin gating",
                "Restart-only settings and invalid values", "Existing recording ownership",
                "Automatic recording and cleanup"));
        try {
            report.start("Settings fixture setup");
            boolean enabled = Boolean.parseBoolean(args[0]);
            Path settings = Path.of("performance.properties").toAbsolutePath();
            Files.deleteIfExists(settings);
            System.setProperty("rtg.diagnostics.settings", settings.toString());
            if (enabled) {
                Files.writeString(settings, "enabled=true\n");
            }

            report.passed();

            report.start("Startup choice and mixin gating");
            check(PerformanceDiagnostics.enabled() == enabled, "startup choice, missing file defaults off");
            PerformanceDiagnosticsPlugin plugin = new PerformanceDiagnosticsPlugin();
            plugin.onLoad("diagnostics");
            check(plugin.shouldApplyMixin("target", "mixin") == enabled, "profiling injections follow startup choice");
            report.passed();

            report.start("Restart-only settings and invalid values");
            PerformanceDiagnostics.save(!enabled);
            check(PerformanceDiagnostics.requested() != enabled, "checkbox choice persisted");
            check(PerformanceDiagnostics.enabled() == enabled, "save does not change current launch");
            check(plugin.shouldApplyMixin("target", "mixin") == enabled, "save does not change mixin decision");
            PerformanceDiagnostics.save(enabled);
            Files.writeString(settings, "enabled=invalid\n");
            check(!PerformanceDiagnostics.requested(), "invalid value defaults off");
            Files.writeString(settings, "bad=\\uNOPE\n");
            check(!PerformanceDiagnostics.requested(), "malformed properties default off");
            PerformanceDiagnostics.save(enabled);
            report.passed();

            report.start("Existing recording ownership");
            try (Recording existing = new Recording()) {
                existing.start();
                PerformanceRecording.start();
                check(running() == 1, "external recording is not duplicated");
            }

            report.passed();

            report.start("Automatic recording and cleanup");
            PerformanceRecording.start();
            check(running() == (enabled ? 1 : 0), "automatic recording respects startup choice");
            PerformanceRecording.start();
            check(running() == (enabled ? 1 : 0), "automatic start is idempotent");
            for (Recording recording : FlightRecorder.getFlightRecorder().getRecordings()) {
                if (recording.getName().equals("RTG Workbench")) {
                    check(recording.getMaxSize() == 256L * 1024 * 1024, "bounded recording size");
                    check(Duration.ofMinutes(30).equals(recording.getMaxAge()), "bounded recording age");
                    check(recording.getDumpOnExit(), "recording survives normal exit");
                    check(ProfilingEvents.contextEnabled(), "context configured");
                    Path output = recording.getDestination();
                    recording.stop();
                    recording.close();
                    check(Files.size(output) > 0, "recording written");
                }
            }

            report.passed();

            report.complete();
            System.out.println("PERFORMANCE DIAGNOSTICS PASS: " + enabled);
        }
        catch (Exception | Error failure) {
            report.failed(failure);
            throw failure;
        }

    }

    private static int running() {

        int count = 0;
        for (Recording recording : FlightRecorder.getFlightRecorder().getRecordings()) {
            if (recording.getState() == RecordingState.RUNNING) {
                count++;
            }
        }

        return count;
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
