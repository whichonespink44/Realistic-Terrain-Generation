package com.whichonespink.rtg.workbench.forge.test;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.workbench.map.MapChunkCoverage;

/**
 * Exercises the real dedicated startup, command, chunk and pregeneration hooks in a disposable world.
 */
@Mod("rtg_workbench_test")
public final class ForgeWorkbenchServerTest {

    private boolean starting;
    private boolean started;
    private boolean sawCoverage;

    public ForgeWorkbenchServerTest() {

        if (FMLEnvironment.dist == Dist.CLIENT) {
            new ForgeWorkbenchClientTest();
            return;
        }

        WorkbenchServerCheckRun.initialise();
        ServerAboutToStartEvent.BUS.addListener(this::starting);
        ServerStartedEvent.BUS.addListener(this::started);
        ServerTickEvent.Post.BUS.addListener(this::tick);
        ServerStoppedEvent.BUS.addListener(this::stopped);
    }

    private void starting(ServerAboutToStartEvent event) {

        try {
            check(!event.getServer().getWorldData().overworldData().isInitialized(),
                "Fresh-world flag still available");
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
                check(
                    event.getServer().overworld().getChunkSource().getGenerator().getBiomeSource() instanceof RtgBiomeSource,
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
            PregenerationLifecycleTest.tick(event.server());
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
            System.out.println("FORGE WORKBENCH SERVER PASS");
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
