package com.whichonespink.rtg.workbench;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.nursery.NurserySettings;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Checks regeneration requests, journal output and workflow boundaries without opening a world.
 *
 * <p>Fixture writes use an isolated Fabric config directory and restore the previous directory
 * afterwards. Runtime assertions cover request serialization and busy phases. Source-order checks
 * guard the reset sequence, but don't execute world closing, chunk deletion or reopening.</p>
 */
final class WorldRegenerationTest {

    static void run() throws Exception {

        serialization();
        check(!WorkbenchWorldAccess.supported(null), "A missing server isn't a supported world");

        // Standalone checks don't have a launched game. Keep Fabric's config root in the test workspace.
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        var configDirectory = loader.getClass().getDeclaredField("configDir");
        configDirectory.setAccessible(true);
        Object previousDirectory = configDirectory.get(loader);
        Path isolated = Path.of("build", "workbench-regeneration-test", "config").toAbsolutePath();
        Files.createDirectories(isolated);
        configDirectory.set(loader, isolated);
        try {
            busyPhases();
            journalWrites(isolated);
        }
        finally {
            configDirectory.set(loader, previousDirectory);
        }

        ordering();
    }

    private static void journalWrites(Path config) throws Exception {

        var write = WorldRegeneration.class.getDeclaredMethod("write", String.class,
            WorldRegeneration.Request.class, String.class);
        write.setAccessible(true);
        Path file = config.resolve("rtg/workbench/offline-reset.json");
        write.invoke(null, "FAILED", null, "Preparation failed");
        var failed = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        check(failed.get("version").getAsInt() == 2 && failed.get("phase").getAsString().equals("FAILED"),
            "Failure journal uses the existing path and version");
        check(failed.get("error").getAsString().equals("Preparation failed"), "Failure details are retained");
        write.invoke(null, "COMPLETE", null, null);
        var complete = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        check(complete.get("phase").getAsString().equals("COMPLETE") && !complete.has("error"),
            "A later journal write replaces the previous failure");
    }

    private static void busyPhases() {

        String previous = WorldRegeneration.phase;
        try {
            for (String phase : List.of("IDLE", "COMPLETE", "FAILED")) {
                WorldRegeneration.phase = phase;
                check(!WorldRegeneration.busy(), "Terminal phase permits another request: " + phase);
            }

            for (String phase : List.of("PREPARING", "CONFIRMING", "CLOSING", "RESETTING", "REOPENING", "RETURNING")) {
                WorldRegeneration.phase = phase;
                check(WorldRegeneration.busy(), "Active phase blocks another request: " + phase);
            }
        }
        finally {
            WorldRegeneration.phase = previous;
        }

    }

    private static void serialization() {

        Gson gson = new Gson();
        for (boolean nursery : List.of(false, true)) {
            var request = new WorldRegeneration.Request("Test world", "C:/test/world", -123456789L,
                -19, 23, 0, -300.25, 123.5, 375.75, -89.5f, 36.25f,
                nursery ? null : GenerationSettings.completePreset(), nursery ? NurserySettings.defaults() : null);
            var journal = new WorldRegeneration.Journal(2, "FAILED", request, "Example failure");
            var tree = gson.toJsonTree(journal).getAsJsonObject();
            check(tree.keySet().equals(Set.of("version", "phase", "request", "error")), "Journal field names");
            var saved = tree.getAsJsonObject("request");
            check(saved.keySet().equals(Set.of("saveId", "root", "seed", "chunkX", "chunkZ", "radius", "x", "y",
                "z", "yaw", "pitch", nursery ? "nursery" : "terrain")), "Request field names and absent mode");
            var restored = gson.fromJson(tree, WorldRegeneration.Journal.class);
            check(gson.toJsonTree(restored).equals(tree), "Request data survives serialization");
            check(restored.request().x() == -300.25 && restored.request().yaw() == -89.5f,
                "Exact player position and orientation survive serialization");
            check(restored.version() == 2 && restored.request().radius() == 0,
                "Journal version and full reset sentinel");
        }

        var old = JsonParser.parseString(
            "{\"version\":2,\"phase\":\"FAILED\",\"request\":null,\"error\":\"Read failed\"}");
        check(gson.fromJson(old, WorldRegeneration.Journal.class).request() == null,
            "Preparation failures can be recorded without a request");
    }

    private static void ordering() throws Exception {

        // These source contracts cover scheduling boundaries that require a running client to execute.
        Path root = Path.of("workbench/common/src/client/java/com/whichonespink/rtg/workbench");
        String client = Files.readString(root.resolve("WorkbenchClient.java"));
        String world = Files.readString(root.resolve("world/WorldRegeneration.java"));
        String access = Files.readString(root.resolve("world/WorkbenchWorldAccess.java"));
        ordered(client, "while (PANEL_KEY.consumeClick())", "WorldRegeneration.tick(client)");
        ordered(world, "closingServer.isShutdown()", "resetOffline(client, pending)");
        String reset = world.substring(world.indexOf("private static void resetOffline"),
            world.indexOf("private static void write"));
        ordered(reset, "validateAndCreateAccess(request.saveId)", "Save identity changed",
            "Selected world changed since confirmation", "MapTileCache.clearDisk", "NurseryStore.install",
            "WorkbenchDataPack.install", "OfflineChunkReset.clear", "write(\"READY_TO_REOPEN\"",
            "client.execute", "phase = \"REOPENING\"", "openWorld(request.saveId");
        ordered(world, "phase = \"RETURNING\"", "server.execute", "Reopened dimension/seed mismatch",
            "getSelectedIds().contains(WorkbenchDataPack.ID)", "if (!menuReset", "player.teleportTo",
            "write(\"COMPLETE\"", "phase = \"COMPLETE\"", "pending = null");
        check(access.contains("isDevelopmentEnvironment()") && access.contains("server.isPublished()")
            && access.contains("!supported(server)"), "Local access retains development, LAN and generator guards");
        check(world.contains("rtg/workbench/offline-reset.json") && world.contains(
                "new Journal(2, phase, request, error)"),
            "Journal path and version stay unchanged");
        check(!world.contains("fromJson"), "The diagnostic journal doesn't resume a reset automatically");
    }

    private static void ordered(String source, String... steps) {

        // Line wrapping doesn't change the order of these workflow calls.
        String compact = source.replaceAll("\\s+", "");
        int position = 0;
        for (String step : steps) {
            String expected = step.replaceAll("\\s+", "");
            int found = compact.indexOf(expected, position);
            check(found >= 0, "Missing or reordered workflow step: " + step);
            position = found + expected.length();
        }
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
