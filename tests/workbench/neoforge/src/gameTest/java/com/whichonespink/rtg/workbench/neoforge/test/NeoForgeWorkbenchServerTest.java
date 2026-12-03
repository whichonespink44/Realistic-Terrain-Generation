package com.whichonespink.rtg.workbench.neoforge.test;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.workbench.map.MapChunkCoverage;

/**
 * Exercises the real dedicated startup, command, chunk and pregeneration hooks in a disposable world.
 */
@Mod(value = "rtg_workbench_test", dist = Dist.DEDICATED_SERVER)
public final class NeoForgeWorkbenchServerTest {

    private boolean starting;
    private boolean started;
    private boolean sawCoverage;

    public NeoForgeWorkbenchServerTest() {

        WorkbenchServerCheckRun.initialise();
        NeoForge.EVENT_BUS.addListener(this::starting);
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::stopped);
    }

    private void starting(ServerAboutToStartEvent event) {

        try {
            check(!event.getServer().getWorldData().overworldData().isInitialized(), "Fresh-world flag still available");
            starting = true;
        }
        catch (RuntimeException | Error exception) {
            WorkbenchServerCheckRun.failed(exception);
            throw exception;
        }
    }

    private void started(ServerStartedEvent event) {

        try {
            check(starting, "Early startup precedes started");
            check(event.getServer().getCommands().getDispatcher().getRoot().getChild("rtgshoreaudit") != null,
                "Shore audit command registered");
            if (Boolean.getBoolean("rtg.test.workbenchServer")) {
                check(event.getServer().overworld().getChunkSource().getGenerator().getBiomeSource() instanceof RtgBiomeSource,
                    "RTG fixture world loaded");
            }

            started = true;
        }
        catch (RuntimeException | Error exception) {
            WorkbenchServerCheckRun.failed(exception);
            throw exception;
        }
    }

    private void tick(ServerTickEvent.Post event) {

        try {
            check(started, "Started precedes end tick");
            sawCoverage |= !MapChunkCoverage.liveSnapshot().isEmpty();
            PregenerationLifecycleTest.tick(event.getServer());
        }
        catch (Exception | Error e) {
            WorkbenchServerCheckRun.failed(e);
            throw new AssertionError(e);
        }
    }

    private void stopped(ServerStoppedEvent event) {

        if (WorkbenchServerCheckRun.failed()) {
            return;
        }

        try {
            check(PregenerationLifecycleTest.complete(), "Pregeneration scenarios completed before shutdown");
            check(sawCoverage, "Server chunk loads reached map coverage during generation");
            check(MapChunkCoverage.liveSnapshot().isEmpty(), "Stopped clears map coverage");
            WorkbenchServerCheckRun.complete();
            System.out.println("NEOFORGE WORKBENCH SERVER PASS");
        }
        catch (RuntimeException | Error exception) {
            WorkbenchServerCheckRun.failed(exception);
            throw exception;
        }
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
