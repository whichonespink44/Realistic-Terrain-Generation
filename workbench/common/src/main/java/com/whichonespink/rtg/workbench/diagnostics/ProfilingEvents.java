package com.whichonespink.rtg.workbench.diagnostics;

import java.time.Duration;

import jdk.jfr.Category;
import jdk.jfr.Enabled;
import jdk.jfr.Event;
import jdk.jfr.EventType;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import jdk.jfr.StackTrace;

/**
 * Defines Workbench's JFR events and configures the expanded profiling recording.
 *
 * <p>The events distinguish queue wait, task execution, client frames, chunk arrival and
 * player context. WorkbenchJfrMixin enables them alongside JVM sampling, blocking, I/O and
 * GC events. Timing hooks check event enablement before collecting their measurements.</p>
 */
public final class ProfilingEvents {

    private static final EventType QUEUE = EventType.getEventType(QueueWait.class);
    private static final EventType FRAME = EventType.getEventType(SlowFrame.class);
    private static final EventType CONTEXT = EventType.getEventType(Context.class);
    private static final EventType ARRIVAL = EventType.getEventType(ChunkArrival.class);

    private ProfilingEvents() {

    }

    public static boolean queueEnabled() {

        return QUEUE.isEnabled();
    }

    public static boolean frameEnabled() {

        return FRAME.isEnabled();
    }

    public static boolean contextEnabled() {

        return CONTEXT.isEnabled();
    }

    public static boolean arrivalEnabled() {

        return ARRIVAL.isEnabled();
    }

    public static void configure(Recording recording) {

        if (!PerformanceDiagnostics.enabled()) {
            return;
        }

        for (String event : new String[]{"minecraft.ChunkGeneration", "minecraft.ServerTickTime",
            "minecraft.WorldLoadFinished", "minecraft.NetworkSummary"}) {
            recording.enable(event).withoutStackTrace();
        }

        recording.enable(QueueWait.class).withThreshold(Duration.ofMillis(10)).withoutStackTrace();
        recording.enable(TaskRun.class).withThreshold(Duration.ofMillis(20)).withStackTrace();
        recording.enable(SlowFrame.class).withThreshold(Duration.ofMillis(25)).withoutStackTrace();
        recording.enable(Context.class).withoutStackTrace();
        recording.enable(ChunkArrival.class).withoutStackTrace();
        recording.enable(Marker.class).withoutStackTrace();
        recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(10));
        recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(20));
        for (String event : new String[]{"jdk.ThreadPark", "jdk.JavaMonitorEnter", "jdk.JavaMonitorWait",
            "jdk.FileRead", "jdk.FileWrite", "jdk.SocketRead", "jdk.SocketWrite"}) {
            recording.enable(event).withThreshold(Duration.ofMillis(10)).withStackTrace();
        }

        for (String event : new String[]{"jdk.GarbageCollection", "jdk.GCPhasePause", "jdk.GCHeapSummary",
            "jdk.SafepointBegin", "jdk.SafepointEnd", "jdk.ExecuteVMOperation"}) {
            recording.enable(event);
        }

        recording.enable("jdk.CPULoad").withPeriod(Duration.ofSeconds(1));
        recording.enable("jdk.ThreadCPULoad").withPeriod(Duration.ofSeconds(1));
    }

    @Enabled(false)
    @Name("rtg.ChunkQueueWait")
    @Label("Chunk dispatcher queue wait")
    @Category("RTG Diagnostics")
    @StackTrace(false)
    public static final class QueueWait extends Event {

        public long chunk;
        public int dispatcher;
        public String submittedThread;
    }

    @Enabled(false)
    @Name("rtg.ChunkTaskRun")
    @Label("Chunk dispatcher runnable duration")
    @Category("RTG Diagnostics")
    public static final class TaskRun extends Event {

        public long chunk;
        public int dispatcher;
    }

    @Enabled(false)
    @Name("rtg.SlowFrame")
    @Label("Slow client frame including pacing")
    @Category("RTG Diagnostics")
    @StackTrace(false)
    public static final class SlowFrame extends Event {

        public boolean renderLevel;
    }

    @Enabled(false)
    @Name("rtg.ProfileContext")
    @Label("Player and server context")
    @Category("RTG Diagnostics")
    @StackTrace(false)
    public static final class Context extends Event {

        public String side;
        public String dimension;
        public long seed;
        public double x;
        public double y;
        public double z;
        public float yaw;
        public int loadedChunks;
        public int pendingMainThreadTasks;
        public int renderDistance;
    }

    @Enabled(false)
    @Name("rtg.ChunkArrival")
    @Label("Client chunk packet applied")
    @Category("RTG Diagnostics")
    @StackTrace(false)
    public static final class ChunkArrival extends Event {

        public int chunkX;
        public int chunkZ;
        public String dimension;
    }

    @Enabled(false)
    @Name("rtg.ProfileMarker")
    @Label("Player performance marker")
    @Category("RTG Diagnostics")
    @StackTrace(false)
    public static final class Marker extends Event {

        public String note;
        public double x;
        public double y;
        public double z;
    }
}
