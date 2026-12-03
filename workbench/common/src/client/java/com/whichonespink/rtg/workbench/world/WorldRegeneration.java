package com.whichonespink.rtg.workbench.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.google.gson.Gson;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.pinklib.io.AtomicFileWriter;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.map.MapScoutingSession;
import com.whichonespink.rtg.workbench.map.MapTileCache;
import com.whichonespink.rtg.workbench.nursery.NurserySettings;
import com.whichonespink.rtg.workbench.nursery.NurseryStore;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;

/**
 * Coordinates applying authoring settings and regenerating a local world or tree nursery.
 *
 * <p>Settings are saved before the world closes. Chunk removal and resource installation
 * run with exclusive save access after the old server has stopped. Reopening validates the
 * world and restores the exit position for requests made in-game.</p>
 *
 * <p>The world-selection action checks and confirms the selected save before resetting it.
 * The journal records progress and failures, but doesn't resume an interrupted reset.</p>
 */
public final class WorldRegeneration {

    public record Request(String saveId, String root, long seed, int chunkX, int chunkZ, int radius, double x, double y,
                          double z, float yaw, float pitch, GenerationSettings terrain, NurserySettings nursery) {

    }

    public record Journal(int version, String phase, Request request, String error) {

    }

    public static volatile String phase = "IDLE";
    public static volatile String failure;
    private static Request pending;
    private static boolean menuReset;
    private static IntegratedServer closingServer;
    private static final Path JOURNAL = RtgPlatform.getConfigDir().resolve("rtg/workbench/offline-reset.json");

    public static void tick(Minecraft client) {

        if (phase.equals("CLOSING") && closingServer != null && closingServer.isShutdown()) {
            closingServer = null;
            resetOffline(client, pending);
            return;
        }

        if (!phase.equals("REOPENING") || pending == null || client.player == null || client.level == null) {
            return;
        }

        var server = client.getSingleplayerServer();
        if (server == null || !server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(
            Path.of(pending.root))) {
            return;
        }

        var request = pending;
        phase = "RETURNING";
        var playerId = client.player.getUUID();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(playerId);
                if (player == null) {
                    throw new IllegalStateException("Returning player unavailable");
                }

                var target = server.getLevel(Level.OVERWORLD);
                if (target == null || target.getSeed() != request.seed || !WorkbenchWorldAccess.supported(server)) {
                    throw new IllegalStateException("Reopened dimension/seed mismatch");
                }

                if (request.nursery == null && !server.getPackRepository().getSelectedIds().contains(
                    WorkbenchDataPack.ID)) {
                    throw new IllegalStateException("Workbench data pack was not enabled; settings were not applied");
                }

                if (!menuReset && (!player.level().dimension().equals(Level.OVERWORLD)
                    || player.position().distanceToSqr(request.x, request.y, request.z) > 0.000001
                    || player.getYRot() != request.yaw || player.getXRot() != request.pitch)) {
                    player.teleportTo(target, request.x, request.y, request.z, Set.of(), request.yaw, request.pitch,
                        false);
                }

                write("COMPLETE", request, null);
                phase = "COMPLETE";
                pending = null;
                client.execute(() -> client.gui.chatListener().handleSystemMessage(Component.literal(
                        menuReset ? "Workbench reset complete. Opened your regenerated world." : "Workbench reset complete. Returned to your exact exit location."),
                    false));
            }
            catch (Exception e) {
                fail(client, request, e);
            }
        });
    }

    public static boolean busy() {

        return !(phase.equals("IDLE") || phase.equals("COMPLETE") || phase.equals("FAILED"));
    }

    public static int request(Minecraft client, GenerationSettings terrain) {

        return request(client, terrain, null);
    }

    public static int requestNursery(Minecraft client, NurserySettings nursery) {

        return request(client, null, nursery);
    }

    private static int request(Minecraft client, GenerationSettings terrain, NurserySettings nursery) {

        try {
            if (!(phase.equals("IDLE") || phase.equals("COMPLETE") || phase.equals("FAILED"))) {
                throw new IllegalStateException("Workbench is already busy");
            }

            var server = WorkbenchWorldAccess.requireLocal(client);
            if (client.player == null || !client.player.level().dimension().equals(Level.OVERWORLD)) {
                throw new IllegalStateException("Enter the RTG Overworld first");
            }

            int radius = OfflineChunkReset.ALL;
            if ((terrain == null) == (nursery == null)) {
                throw new IllegalStateException("Select exactly one workbench mode");
            }

            if (TreeNursery.isWorld(server.overworld()) != (nursery != null)) {
                throw new IllegalStateException("Workbench mode does not match world");
            }

            if (nursery != null) {
                NurseryStore.save(server.overworld().getSeed(), nursery);
            }
            else {
                GenerationSettingsStore.apply(server.overworld().getSeed(), terrain);
            }

            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();

            // Offline removal requires the disposable marker before the server closes.
            if (!Files.isRegularFile(root.resolve(OfflineChunkReset.MARKER))) {
                AtomicFileWriter.writeUtf8(root.resolve(OfflineChunkReset.MARKER), "offline-workbench-1\n");
            }

            var p = client.player;
            var request = new Request(root.getFileName().toString(), root.toString(),
                server.getLevel(Level.OVERWORLD).getSeed(),
                p.chunkPosition().x(), p.chunkPosition().z(), radius, p.getX(), p.getY(), p.getZ(), p.getYRot(),
                p.getXRot(), terrain, nursery);
            write("REQUESTED", request, null);
            MapScoutingSession.invalidate();
            menuReset = false;
            pending = request;
            failure = null;
            phase = "CLOSING";
            closingServer = server;
            client.execute(() -> {
                try {
                    client.disconnect(new GenericMessageScreen(Component.literal(
                            radius == OfflineChunkReset.ALL ? "Workbench: resetting all RTG Overworld chunks..." : "Workbench: resetting " + ((radius * 2 + 1) * 16) + "x" + ((radius * 2 + 1) * 16) + " blocks...")),
                        false);
                }
                catch (Exception e) {
                    fail(client, request, e);
                }
            });
            return 1;
        }
        catch (Exception e) {
            client.gui.chatListener().handleSystemMessage(Component.literal("Workbench: " + e.getMessage()), false);
            return 0;
        }
    }

    public static void requestSelected(Minecraft client, String saveId, Screen parent) {

        if (busy() || client.level != null || client.getSingleplayerServer() != null || !RtgPlatform.isDevelopmentEnvironment()) {
            return;
        }

        phase = "PREPARING";
        client.gui.setScreen(new GenericMessageScreen(Component.literal("Workbench: checking selected world...")));
        CompletableFuture.runAsync(() -> {
            try {
                final long seed;
                final Request request;
                final String name;
                try (var access = client.getLevelSource().validateAndCreateAccess(saveId)) {
                    seed = WorldRegenerationCheck.seed(access);
                    Path root = access.getLevelPath(LevelResource.ROOT).toRealPath();
                    var terrain = GenerationSettingsStore.source(
                        GenerationSettingsStore.project());
                    request = new Request(saveId, root.toString(), seed, 0, 0, OfflineChunkReset.ALL, 0, 0, 0, 0, 0,
                        terrain, null);
                    name = access.fixAndGetSummary().getLevelName();
                }

                client.execute(() -> {
                    phase = "CONFIRMING";
                    client.gui.setScreen(new ConfirmScreen(yes -> {
                        if (!yes) {
                            phase = "IDLE";
                            client.gui.setScreen(parent);
                            return;
                        }

                        menuReset = true;
                        pending = request;
                        failure = null;
                        MapScoutingSession.invalidate();
                        client.gui.setScreen(new GenericMessageScreen(
                            Component.literal("Workbench: applying settings and resetting Overworld...")));
                        resetOffline(client, request);
                    }, Component.literal("Apply & Regenerate: " + name), Component.literal(
                        "Seed: " + seed + ". Apply current source defaults and DELETE ALL Overworld chunks, builds, entities and points of interest. Other dimensions and player data are kept. The world opens when complete."),
                        Component.literal("Apply & Regenerate"), Component.literal("Cancel")));
                });
            }
            catch (Exception e) {
                fail(client, null, e);
            }
        });
    }

    private static void resetOffline(Minecraft client, Request request) {

        phase = "RESETTING";
        CompletableFuture.runAsync(() -> {
            try {
                write("RESETTING", request, null);
                try (var access = client.getLevelSource().validateAndCreateAccess(request.saveId)) {
                    if (!access.getLevelPath(LevelResource.ROOT).toRealPath().equals(
                        Path.of(request.root).toRealPath())) {
                        throw new IllegalStateException("Save identity changed");
                    }

                    if (menuReset) {
                        if (WorldRegenerationCheck.seed(access) != request.seed) {
                            throw new IllegalStateException("Selected world changed since confirmation");
                        }

                        if (!Files.isRegularFile(Path.of(request.root).resolve(OfflineChunkReset.MARKER))) {
                            AtomicFileWriter.writeUtf8(Path.of(request.root).resolve(OfflineChunkReset.MARKER),
                                "offline-workbench-1\n");
                        }
                    }

                    MapTileCache.clearDisk(Path.of(request.root));
                    if (request.nursery != null) {
                        NurseryStore.install(access.getLevelPath(LevelResource.ROOT), request.nursery);
                    }
                    else {
                        WorkbenchDataPack.install(access.getLevelPath(LevelResource.ROOT), request.terrain);
                    }

                    int count = OfflineChunkReset.clear(access, Path.of(request.root), request.chunkX, request.chunkZ,
                        request.radius);
                    Rtg.LOGGER.info("WORKBENCH_OFFLINE_RESET save={} chunks={} centre={},{} radius={}", request.saveId,
                        count < 0 ? "all" : count, request.chunkX, request.chunkZ, request.radius);
                }

                write("READY_TO_REOPEN", request, null);
                client.execute(() -> {
                    try {
                        phase = "REOPENING";
                        client.createWorldOpenFlows().openWorld(request.saveId, () ->
                            fail(client, request, new IllegalStateException(
                                "Reopening cancelled; cleared chunks will generate on your next join.")));
                    }
                    catch (Exception e) {
                        fail(client, request, e);
                    }
                });
            }
            catch (Exception e) {
                fail(client, request, e);
            }
        });
    }

    private static void write(String phase, Request request, String error) throws IOException {

        AtomicFileWriter.writeUtf8(JOURNAL, new Gson().toJson(new Journal(2, phase, request, error)));
    }

    private static void fail(Minecraft client, Request request, Exception error) {

        failure = error.toString();
        phase = "FAILED";
        try {
            write("FAILED", request, failure);
        }
        catch (Exception ignored) {
        }

        Rtg.LOGGER.error("Workbench offline reset failed; settings/request retained at {}", JOURNAL, error);
        client.execute(() -> {
            if (client.level == null) {
                client.gui.setScreen(new AlertScreen(() -> client.gui.setScreen(new TitleScreen()),
                    Component.literal("Workbench reset did not complete"), Component.literal(
                    failure + " Request saved in config/rtg/workbench/offline-reset.json. No reset will run automatically on your next join.")));
            }
            else {
                client.gui.chatListener().handleSystemMessage(Component.literal("Workbench failed: " + failure), false);
            }
        });
    }

    private WorldRegeneration() {

    }
}
