package com.whichonespink.rtg.workbench.diagnostics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.time.Duration;

import jdk.jfr.Configuration;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

import com.whichonespink.rtg.Rtg;

/**
 * Starts a bounded automatic recording for opted-in authoring launches.
 *
 * <p>An existing startup recording belongs to the launcher and isn't duplicated or stopped here.
 * Ordinary launches write their recording under debug on JVM exit.
 */
public final class PerformanceRecording {

    private PerformanceRecording() {

    }

    public static void start() {

        if (!PerformanceDiagnostics.enabled() || !FlightRecorder.isAvailable()) {
            return;
        }

        for (Recording existing : FlightRecorder.getFlightRecorder().getRecordings()) {
            if (existing.getState() == RecordingState.RUNNING) {
                return;
            }
        }

        Recording recording = null;
        try {
            Path directory = Path.of("debug", "rtg-performance");
            Files.createDirectories(directory);
            recording = new Recording(Configuration.getConfiguration("profile"));
            recording.setName("RTG Workbench");
            recording.setToDisk(true);
            recording.setMaxAge(Duration.ofMinutes(30));
            recording.setMaxSize(256L * 1024 * 1024);
            recording.setDestination(directory.resolve("session-" + System.currentTimeMillis() + ".jfr"));
            recording.setDumpOnExit(true);
            ProfilingEvents.configure(recording);
            recording.start();
            Rtg.LOGGER.info("Workbench performance recording started: {}", recording.getDestination());
        }
        catch (IOException | ParseException | RuntimeException exception) {
            if (recording != null) {
                recording.close();
            }

            Rtg.LOGGER.warn("Could not start Workbench performance recording", exception);
        }
    }
}
