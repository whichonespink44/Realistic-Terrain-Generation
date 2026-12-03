package com.whichonespink.rtg.workbench.pregeneration;

import net.minecraft.server.MinecraftServer;

/**
 * Supplies client-owned access checks without linking the controller to client classes.
 * Command eligibility and an active job's LAN pause are deliberately separate checks.
 */
public interface PregenerationAccess {

    PregenerationAccess UNAVAILABLE = new PregenerationAccess() {

        @Override
        public boolean canCommand(MinecraftServer server) {

            return false;
        }

        @Override
        public boolean isPublished(MinecraftServer server) {

            return false;
        }
    };

    boolean canCommand(MinecraftServer server);

    boolean isPublished(MinecraftServer server);
}
