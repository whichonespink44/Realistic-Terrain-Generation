package com.whichonespink.rtg.diagnostics;

import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Collects optional screenshot metadata and attaches it after Minecraft saves the image.
 *
 * <p>Capture requires the client thread and an unpublished integrated-server Overworld. Camera and player
 * details are captured first, server observations and applied settings are gathered on the server thread,
 * then terrain predictions use a private TerrainSampler on a bounded worker queue.
 *
 * <p>The success callback identifies the saved PNG before metadata is embedded. Failures are logged without
 * turning a saved screenshot into a failed capture. Reports include the world seed, coordinates and applied
 * settings, so they're intended to be reviewed before sharing. Workbench can supply its own collector.
 */
public final class ScreenshotDiagnostics {

    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8), task -> {
        var thread = new Thread(task, "RTG screenshot diagnostics");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.AbortPolicy());
    public static java.util.function.BiFunction<Minecraft, Boolean, CompletableFuture<JsonObject>> collector = ScreenshotDiagnostics::collect;

    public static boolean supported(Minecraft client) {

        return client.isSameThread() && client.player != null && client.level != null && client.level.dimension().equals(
            Level.OVERWORLD) && client.getSingleplayerServer() != null && !client.getSingleplayerServer().isPublished();
    }

    public static Consumer<Component> attach(java.io.File directory, Consumer<Component> original) {

        var client = Minecraft.getInstance();
        if (!com.whichonespink.rtg.client.RtgClient.embedScreenshotDebugData || !supported(client)) {
            return original;
        }

        CompletableFuture<JsonObject> report;
        try {
            if (collector == null) {
                return original;
            }

            if (!RtgPlatform.isModLoaded(
                "rtg_workbench") && !(client.getSingleplayerServer().overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noiseGenerator && GenerationIdentity.rtg(
                noiseGenerator.generatorSettings()))) {
                return original;
            }

            report = collector.apply(client, true);
        }
        catch (Exception exception) {
            Rtg.LOGGER.warn("Cannot capture RTG screenshot metadata", exception);
            return original;
        }

        return message -> {
            if (!(message.getContents() instanceof TranslatableContents translation) || !translation.getKey().equals(
                "screenshot.success") || translation.getArgs().length == 0 || !(translation.getArgs()[0] instanceof Component filename)) {
                original.accept(message);
                return;
            }

            String name = filename.getString();
            if (!name.endsWith(".png") || !Path.of(name).getFileName().toString().equals(name)) {
                original.accept(message);
                return;
            }

            Path png = directory.toPath().resolve("screenshots").resolve(name);
            report.thenAcceptAsync(data -> {
                    try {
                        data.addProperty("screenshot", name);
                        PngDiagnostics.embed(png, GSON.toJson(data));
                        Rtg.LOGGER.info("RTG screenshot data saved: {}", png.getFileName());
                    }
                    catch (Exception e) {
                        throw new CompletionException(e);
                    }
                }, WORKER)
                .exceptionally(failure -> {
                    Rtg.LOGGER.warn("RTG screenshot data failed", failure);
                    client.execute(() -> client.gui.chatListener().handleSystemMessage(
                        Component.translatable("rtg.screenshot.metadata_failed"), false));
                    return null;
                })
                .whenComplete((unused, error) -> client.execute(() -> original.accept(message)));
        };
    }

    public static CompletableFuture<JsonObject> collect(Minecraft client, boolean full) {

        if (!supported(client)) {
            return CompletableFuture.failedFuture(new IllegalStateException("Diagnostics require a local Overworld"));
        }

        var camera = client.gameRenderer.mainCamera();
        var pos = camera.position();
        double x = pos.x, y = pos.y, z = pos.z;
        float yaw = camera.yRot(), pitch = camera.xRot();
        var data = new JsonObject();
        data.addProperty("schema_version", 3);
        data.addProperty("experiment_version", "terrain-profiles-1");
        data.addProperty("captured_at", java.time.Instant.now().toString());
        data.addProperty("minecraft_version", net.minecraft.SharedConstants.getCurrentVersion().name());
        data.addProperty("rtg_version", RtgPlatform.getModInfo("rtg").orElseThrow().version());
        var view = new JsonObject();
        view.addProperty("x", x);
        view.addProperty("y", y);
        view.addProperty("z", z);
        view.addProperty("yaw", yaw);
        view.addProperty("pitch", pitch);
        view.addProperty("fov", camera.getFov());
        view.addProperty("render_distance_chunks", client.options.renderDistance().get());
        view.addProperty("width_pixels", client.getWindow().getWidth());
        view.addProperty("height_pixels", client.getWindow().getHeight());
        data.add("camera", view);
        var player = new JsonObject();
        player.addProperty("x", client.player.getX());
        player.addProperty("y", client.player.getY());
        player.addProperty("z", client.player.getZ());
        player.addProperty("yaw", client.player.getYRot());
        player.addProperty("pitch", client.player.getXRot());
        data.add("player", player);
        data.addProperty("screen",
            client.gui.screen() == null ? "world" : client.gui.screen().getClass().getSimpleName());
        var placementTargets = com.whichonespink.rtg.diagnostics.ScreenshotPlacement.capture(client);
        var server = client.getSingleplayerServer();
        return server.submit(() -> {
            var level = server.overworld();
            var generator = level.getChunkSource().getGenerator();
            if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
                throw new IllegalStateException("Not a native noise generator");
            }

            data.addProperty("sampled_at", java.time.Instant.now().toString());
            data.addProperty("seed", Long.toString(level.getSeed()));
            data.addProperty("dimension", "minecraft:overworld");
            data.addProperty("game_time", level.getGameTime());
            data.addProperty("raining", level.isRaining());
            data.addProperty("thundering", level.isThundering());
            data.addProperty("sea_level", noise.getSeaLevel());
            data.addProperty("noise_settings",
                noise.generatorSettings().unwrapKey().map(k -> k.identifier().toString()).orElse("inline"));
            data.addProperty("experiment_version",
                generator.getBiomeSource() instanceof RtgBiomeSource mode && mode.complete() ? "complete-4" : "terrain-profiles-1");
            data.addProperty("profile_selection_active",
                generator.getBiomeSource() instanceof RtgBiomeSource biomeSource && biomeSource.active());
            GenerationSettings applied;
            try {
                applied = WorldSettingsSnapshot.applied(server);
                data.add("applied_settings", GSON.toJsonTree(applied));
            }
            catch (Exception exception) {
                throw new CompletionException(exception);
            }

            if (applied.complete() && applied.simplex().enabledCount() > 0) {
                data.addProperty("experiment_version", "opensimplex2s-profiles-9-shallow-bowls-cache1");
            }

            if (applied.complete() && applied.simplex().aridRegions()) {
                data.addProperty("experiment_version", "arid-dunes-10-post-shelf-restored");
            }

            data.addProperty("climate_region_breadth", applied.world().climateBreadth());
            data.addProperty("continentalness_land_bias", applied.world().landBias());
            data.addProperty("continentalness_breadth", applied.world().continentalBreadth());
            data.addProperty("organised_landmasses", applied.world().organisedLand());
            data.addProperty("ocean_basin_depth_adjustment", applied.oceanDepthAdjustment());
            data.addProperty("ocean_shelf_depth_adjustment", applied.shelfDepthAdjustment());
            data.addProperty("landward_adjustment", applied.world().landAdjustment());
            data.addProperty("continentalness_adjustment", applied.world().continentalAdjustment());
            data.addProperty("river_spread_adjustment", applied.world().riverSpread());
            if (applied.complete() && applied.world().climateBreadth() != 1) {
                data.addProperty("experiment_version", "climate-breadth-1");
            }

            if (applied.complete()) {
                data.addProperty("river_experiment", "independent-lakes-shores-2");
            }

            var position = BlockPos.containing(x, y, z);
            var loaded = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
            if (loaded != null) {
                var observed = new JsonObject();
                observed.addProperty("biome_at_camera",
                    level.getBiome(position).unwrapKey().orElseThrow().identifier().toString());
                int top = loaded.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, position.getX() & 15,
                    position.getZ() & 15);
                observed.addProperty("motion_blocking_no_leaves_top_y", top);
                observed.addProperty("top_block",
                    loaded.getBlockState(new BlockPos(position.getX(), top, position.getZ())).toString());
                data.add("loaded_column_observation", observed);
            }

            var placement = com.whichonespink.rtg.diagnostics.ScreenshotPlacement.observe(level, placementTargets);
            data.add("placement_diagnostics", placement);
            var settings = noise.generatorSettings().value();
            var registries = server.registryAccess();
            long seed = level.getSeed();
            var biomes = generator.getBiomeSource();
            var tuning = applied;
            return (java.util.function.Supplier<JsonObject>) () -> {
                var sample = new TerrainSampler(registries, biomes, seed, settings);
                com.whichonespink.rtg.diagnostics.ScreenshotPlacement.trace(placement, sample);
                data.addProperty("sampling_note",
                    "Private native RandomState from loaded generator settings. Base heights exclude carvers, surface painting, features and structures. Ahead samples are horizontal probes, not visible-hit raycasts; no chunks are generated. Erosion is the shared region signal when profiles are active. Seed is a string to preserve all 64 bits.");
                data.add("camera_signals",
                    GSON.toJsonTree(sample.signals((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z))));
                var points = new JsonArray();
                points.add(
                    ScreenshotTerrainSamples.point(sample, (int) Math.floor(x), (int) Math.floor(z), "camera_column",
                        tuning));
                if (full) {
                    for (int distance : new int[]{64, 128, 256, 512}) {
                        for (int side : new int[]{-1, 0, 1}) {
                            double a = Math.toRadians(yaw), lateral = side * distance * .35;
                            int px = (int) Math.floor(
                                x - Math.sin(a) * distance + Math.cos(a) * lateral), pz = (int) Math.floor(
                                z + Math.cos(a) * distance + Math.sin(a) * lateral);
                            points.add(
                                ScreenshotTerrainSamples.point(sample, px, pz, "ahead_" + distance + "_lateral_" + side,
                                    tuning));
                        }
                    }
                }

                data.add("terrain_samples", points);
                return data;
            };
        }).thenApplyAsync(java.util.function.Supplier::get, WORKER);
    }

}
