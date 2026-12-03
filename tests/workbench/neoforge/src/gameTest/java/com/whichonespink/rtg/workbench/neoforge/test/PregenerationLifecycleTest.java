package com.whichonespink.rtg.workbench.neoforge.test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.workbench.neoforge.NeoForgePregenerationTicket;
import com.whichonespink.rtg.workbench.pregeneration.ChunkPregenerator;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationAccess;

/**
 * Exercises pregeneration's real chunk futures and journal in a disposable server world.
 * The fixture supplies command access without loading client classes on the dedicated server.
 */
public final class PregenerationLifecycleTest {

    private static final String[] GROUPS = {"Ticket and access guards", "Generation and pause",
        "Checkpoint restoration", "LAN pause", "Resume and cancel", "Cancelled restoration", "Stop and release"};
    private static final Access ACCESS = new Access();
    private static int phase;
    private static int ticks;
    private static int saved;
    private static Path journal;

    public static void tick(MinecraftServer server) throws Exception {

        if (phase < GROUPS.length) {
            WorkbenchServerCheckRun.start(GROUPS[phase]);
        }

        var view = ChunkPregenerator.view();
        String progress = "phase=" + phase + ", state=" + view.state() + ", done=" + view.done()
            + ", saved=" + view.saved() + ", detail=" + view.detail();
        check(++ticks < 1600, "Pregeneration fixture timed out: " + progress);
        check(!view.state().equals("Error"), "Pregeneration failed: " + progress);
        switch (phase) {
            case 0 -> {
                check(NeoForgePregenerationTicket.get() == BuiltInRegistries.TICKET_TYPE.getValue(
                    Rtg.id("workbench_pregeneration")), "registered ticket identity");
                ChunkPregenerator.command(server, "Start", 0, 0);
                check(!ChunkPregenerator.view().active(), "server-safe default denies commands");
                ChunkPregenerator.access(ACCESS);
                journal = server.getWorldPath(LevelResource.ROOT).resolve(ChunkPregenerator.FILE);
                ChunkPregenerator.command(server, "Start", 0, 0);
                check(ChunkPregenerator.view().active(), "start accepted by fixture access");
                Object current = field(null, "current");
                invoke("tick", null);
                invoke("stopping", null);
                check(field(null, "current") == current, "foreign server callbacks ignored");
                phase++;
            }
            case 1 -> {
                if (view.done() > 0) {
                    ChunkPregenerator.command(server, "Pause", 0, 0);
                    phase++;
                }
            }
            case 2 -> {
                if (view.state().equals("Paused")) {
                    check(view.done() == view.saved(), "pause checkpoints completed targets");
                    check(field(field(null, "current"), "held") == null, "pause releases ticket");
                    saved = view.saved();
                    invoke("stopping", server);
                    invoke("started", server);
                    check(ChunkPregenerator.view().state().equals("Paused")
                        && ChunkPregenerator.view().done() == saved, "saved job restores paused at checkpoint");
                    ChunkPregenerator.command(server, "Resume", 0, 0);
                    ACCESS.published = true;
                    phase++;
                }
            }
            case 3 -> {
                if (view.state().equals("Paused")) {
                    check(view.done() == saved, "LAN pause doesn't request another target");
                    ACCESS.published = false;
                    ChunkPregenerator.command(server, "Resume", 0, 0);
                    phase++;
                }
            }
            case 4 -> {
                if (view.done() > saved) {
                    ChunkPregenerator.command(server, "Cancel", 0, 0);
                    phase++;
                }
            }
            case 5 -> {
                if (view.state().equals("Cancelled")) {
                    check(view.done() == view.saved() && !view.active(), "cancel checkpoints and stops");
                    invoke("stopping", server);
                    invoke("started", server);
                    check(ChunkPregenerator.view().state().equals("Cancelled"), "cancelled journal restored");
                    ChunkPregenerator.command(server, "Start", 64, 64);
                    phase++;
                }
            }
            case 6 -> {
                Object job = field(null, "current");
                if (field(job, "held") != null) {
                    byte[] before = Files.readAllBytes(journal);
                    invoke("stopping", server);
                    check(field(job, "held") == null && field(null, "current") == null,
                        "stop releases held ticket and controller");
                    check(Arrays.equals(before, Files.readAllBytes(journal)), "stop doesn't advance journal");
                    check(ChunkPregenerator.view().state().equals("Idle"), "stop clears published view");
                    ChunkPregenerator.access(PregenerationAccess.UNAVAILABLE);
                    System.out.println(
                        "PREGEN HOOKS PASS: ticket identity, guards, pause, resume, LAN, cancel, restore and stop");
                    phase++;
                    WorkbenchServerCheckRun.start("Shutdown and map cleanup");
                    server.halt(false);
                }
            }
            default -> {
            }
        }
    }

    public static boolean complete() {

        return phase == 7;
    }

    private static Object field(Object target, String name) throws Exception {

        Field field = ChunkPregenerator.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void invoke(String name, MinecraftServer server) throws Exception {

        Method method = ChunkPregenerator.class.getDeclaredMethod(name, MinecraftServer.class);
        method.setAccessible(true);
        method.invoke(null, server);
    }

    private static final class Access implements PregenerationAccess {

        private boolean published;

        @Override
        public boolean canCommand(MinecraftServer server) {

            return true;
        }

        @Override
        public boolean isPublished(MinecraftServer server) {

            return published;
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
