package com.whichonespink.rtg.workbench.world;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.server.MinecraftServer;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Sets newly created worlds to noon with time progression disabled for authoring.
 *
 * <p>The new-world flag is captured before level initialisation changes it. Commands run
 * once the server has started, so reopening an existing world doesn't overwrite its time
 * or game rules. This hook isn't restricted to RTG generators.</p>
 */
public final class WorkbenchWorldDefaults {

    private static final Set<MinecraftServer> NEW_WORLDS = Collections.newSetFromMap(new IdentityHashMap<>());

    public static void register(WorkbenchServerHooks hooks) {

        hooks.starting(WorkbenchWorldDefaults::starting);
        hooks.started(WorkbenchWorldDefaults::started);
        hooks.stopped(NEW_WORLDS::remove);
    }

    static void starting(MinecraftServer server) {

        // Capture vanilla's new-world flag before level initialisation sets it to true.
        if (!server.getWorldData().overworldData().isInitialized()) {
            NEW_WORLDS.add(server);
        }
    }

    static void started(MinecraftServer server) {

        if (!NEW_WORLDS.remove(server)) {
            return;
        }

        var source = server.createCommandSourceStack().withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, "gamerule advance_time false");
        server.getCommands().performPrefixedCommand(source, "time set minecraft:noon");
    }

    private WorkbenchWorldDefaults() {

    }
}
