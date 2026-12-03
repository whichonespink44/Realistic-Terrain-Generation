package com.whichonespink.rtg.workbench.pregeneration;

import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;

import net.minecraft.client.Minecraft;

import com.whichonespink.pinklib.io.AtomicFileWriter;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.platform.WorkbenchClientHooks;

/**
 * Temporarily reduces client load while a pregeneration job is active.
 *
 * <p>The original render distance, frame limit and focus-pause setting are journalled before
 * changing them. Restoration runs when the job becomes inactive or the client stops, with
 * startup recovery if the previous run didn't finish restoring options.</p>
 *
 * <p>All option changes run on the client thread. A recovery failure requests a pause for an
 * active job instead of continuing with uncertain option state.</p>
 */
public final class PregenerationClientOptions {

    private record Original(int distance, int fps, boolean pauseOnLostFocus) {

    }

    private static final Path FILE = RtgPlatform.getConfigDir().resolve("rtg/workbench/pregeneration-options.json");
    private static Original original;
    private static boolean recovered;

    public static void register(WorkbenchClientHooks hooks) {

        hooks.endTick(PregenerationClientOptions::tick);
        hooks.stopping(PregenerationClientOptions::stopping);
    }

    private static void tick(Minecraft c) {

        try {
            if (!recovered) {
                if (Files.exists(FILE)) {
                    original = new Gson().fromJson(Files.readString(FILE), Original.class);
                    restore(c);
                }

                recovered = true;
            }

            boolean active = c.getSingleplayerServer() != null && ChunkPregenerator.view().active();
            if (active && original == null) {
                original = new Original(c.options.renderDistance().get(), c.options.framerateLimit().get(),
                    c.options.pauseOnLostFocus);
                try {
                    AtomicFileWriter.writeUtf8(FILE, new Gson().toJson(original));
                }
                catch (Exception e) {
                    original = null;
                    throw e;
                }

                c.options.renderDistance().set(Math.min(original.distance, 8));
                c.options.framerateLimit().set(Math.min(original.fps, 60));
                c.options.pauseOnLostFocus = false;
                c.options.broadcastOptions();
            }
            else if (!active && original != null) {
                restore(c);
            }
        }
        catch (Exception e) {
            Rtg.LOGGER.error("Could not apply/restore pre-generation client options", e);
            var server = c.getSingleplayerServer();
            if (server != null && ChunkPregenerator.view().active()) {
                server.execute(() -> ChunkPregenerator.command(server, "Pause", 0, 0));
            }
        }
    }

    private static void stopping(Minecraft c) {

        try {
            restore(c);
        }
        catch (Exception e) {
            Rtg.LOGGER.error("Pre-generation options will be recovered next launch", e);
        }
    }

    private static void restore(Minecraft c) throws Exception {

        if (original == null) {
            return;
        }

        c.options.renderDistance().set(original.distance);
        c.options.framerateLimit().set(original.fps);
        c.options.pauseOnLostFocus = original.pauseOnLostFocus;
        c.options.broadcastOptions();
        c.options.save();
        Files.deleteIfExists(FILE);
        original = null;
    }

    private PregenerationClientOptions() {

    }
}
