package com.whichonespink.rtgtest.depth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.platform.RtgServerLifecycle;

/**
 * Checks real startup binding and saved opt-in state, then waits for a clean shutdown before reporting success.
 */
public final class OceanDepthServerChecks {

    private static boolean passed;

    public static void register() {

        if (System.getProperty("rtg.test.depthStage") != null) {
            RtgServerLifecycle.started(OceanDepthServerChecks::started);
            RtgServerLifecycle.stopped(OceanDepthServerChecks::stopped);
        }
    }

    private static void started(MinecraftServer server) {

        boolean installed = Boolean.getBoolean("rtg.test.depthInstalled");
        check(RtgPlatform.isModLoaded("rtg_deeper_oceans") == installed, "Packaged addon presence");
        var generator = server.overworld().getChunkSource().getGenerator();
        if (Boolean.getBoolean("rtg.test.depthVanilla")) {
            check(!(generator.getBiomeSource() instanceof RtgBiomeSource), "Vanilla generator unchanged");
        }
        else {
            check(generator.getBiomeSource() instanceof RtgBiomeSource, "RTG generator");
            var source = (RtgBiomeSource) generator.getBiomeSource();
            check(source.authoring().coast().oceanFloor() == Double.parseDouble(
                System.getProperty("rtg.test.depthOcean")), "Resolved ocean floor");
            check(source.authoring().coast().shelfHeight() == Double.parseDouble(
                System.getProperty("rtg.test.depthShelf")), "Resolved shelf height");
        }

        Path settings = server.getWorldPath(LevelResource.ROOT).resolve("rtg/addons/rtg_deeper_oceans.json");
        check(Files.exists(settings) == Boolean.getBoolean("rtg.test.depthSaved"), "Explicit saved opt-in");
        passed = true;
        server.halt(false);
    }

    private static void stopped(MinecraftServer server) {

        if (!passed) {
            return;
        }

        try {
            Files.writeString(Path.of(System.getProperty("rtg.test.depthCompletion")),
                System.getProperty("rtg.test.depthStage"));
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot record depth test completion", exception);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private OceanDepthServerChecks() {

    }
}
