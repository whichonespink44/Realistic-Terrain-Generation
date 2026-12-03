package com.whichonespink.rtg.workbench.diagnostics;

import java.time.Instant;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.diagnostics.ScreenshotPlacement;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.surface.biome.SurfaceGeography;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.noise.DuneDensity;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.nursery.NurseryScreen;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.preview.TerrainPreviewScreen;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;

/**
 * Builds authoring diagnostics for screenshots and the applied-world readout.
 *
 * <p>Camera and screen state are captured on the client thread. Applied settings and loaded
 * world observations are read on the server thread, then private terrain sampling runs on a
 * bounded worker queue without generating chunks. Nursery worlds return specimen data instead.</p>
 *
 * <p>Predicted base heights don't include later carving, surface painting or decorations.
 * Saved drafts and applied settings are reported separately so a pending edit isn't mistaken
 * for the settings that generated the world.</p>
 */
public final class WorkbenchScreenshotDiagnostics {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8), r -> {
        var t = new Thread(r, "RTG screenshot diagnostics");
        t.setDaemon(true);
        return t;
    }, new ThreadPoolExecutor.AbortPolicy());

    public static boolean supported(Minecraft c) {

        return RtgPlatform.isDevelopmentEnvironment() && c.isSameThread() && c.player != null && c.level != null && c.level.dimension().equals(
            Level.OVERWORLD) && c.getSingleplayerServer() != null && !c.getSingleplayerServer().isPublished();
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
        data.addProperty("captured_at", Instant.now().toString());
        data.addProperty("minecraft_version", SharedConstants.getCurrentVersion().name());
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
        if (client.gui.screen() instanceof TerrainPreviewScreen screen) {
            data.add("workbench_view", screen.diagnosticView());
        }

        if (client.gui.screen() instanceof WorkbenchScreen screen) {
            data.add("workbench_view", screen.diagnosticView());
        }

        data.addProperty("screen",
            client.gui.screen() == null ? "world" : client.gui.screen().getClass().getSimpleName());
        if (client.gui.screen() instanceof NurseryScreen screen) {
            data.add("nursery_draft", GSON.toJsonTree(screen.draft()));
        }

        var placementTargets = ScreenshotPlacement.capture(client);
        var server = client.getSingleplayerServer();
        return server.submit(() -> {
            var level = server.overworld();
            var generator = level.getChunkSource().getGenerator();
            if (TreeNursery.isWorld(level)) {
                data.addProperty("experiment_version", "tree-nursery-1");
                data.addProperty("seed", Long.toString(level.getSeed()));
                var report = TreeNursery.current;
                if (report != null) {
                    data.add("nursery", GSON.toJsonTree(report));
                    int slot = Math.clamp((int) Math.round((x - 8) / report.settings().spacing()), 0, 19);
                    data.add("nearest_specimen", GSON.toJsonTree(report.specimens().get(slot)));
                }

                return (Supplier<JsonObject>) () -> data;
            }

            if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
                throw new IllegalStateException("Not a native noise generator");
            }

            data.addProperty("sampled_at", Instant.now().toString());
            data.addProperty("seed", Long.toString(level.getSeed()));
            data.addProperty("world", server.getWorldPath(LevelResource.ROOT).getFileName().toString());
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
                generator.getBiomeSource() instanceof RtgBiomeSource p && p.active());
            GenerationSettings applied;
            try {
                applied = WorldSettingsSnapshot.applied(server);
                data.add("applied_workbench_settings", GSON.toJsonTree(applied));
                data.add("saved_draft", GSON.toJsonTree(GenerationSettingsStore.read(level.getSeed(), server)));
            }
            catch (Exception e) {
                applied = GenerationSettings.defaults();
                data.addProperty("settings_read_error", e.toString());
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

            var at = BlockPos.containing(x, y, z);
            var loaded = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (loaded != null) {
                var observed = new JsonObject();
                observed.addProperty("biome_at_camera",
                    level.getBiome(at).unwrapKey().orElseThrow().identifier().toString());
                int top = loaded.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() & 15, at.getZ() & 15);
                observed.addProperty("motion_blocking_no_leaves_top_y", top);
                observed.addProperty("top_block",
                    loaded.getBlockState(new BlockPos(at.getX(), top, at.getZ())).toString());
                data.add("loaded_column_observation", observed);
            }

            var placement = ScreenshotPlacement.observe(level, placementTargets);
            data.add("placement_diagnostics", placement);
            var settings = noise.generatorSettings().value();
            var registries = server.registryAccess();
            long seed = level.getSeed();
            var biomes = generator.getBiomeSource();
            var tuning = applied;
            return (Supplier<JsonObject>) () -> {
                var sample = new TerrainSampler(registries, biomes, seed, settings);
                ScreenshotPlacement.trace(placement, sample);
                data.addProperty("sampling_note",
                    "Private native RandomState from loaded generator settings. Base heights exclude carvers, surface painting, features and structures. Ahead samples are horizontal probes, not visible-hit raycasts; no chunks are generated. Erosion is the shared region signal when profiles are active. Seed is a string to preserve all 64 bits.");
                data.add("camera_signals",
                    GSON.toJsonTree(sample.signals((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z))));
                var points = new JsonArray();
                points.add(point(sample, (int) Math.floor(x), (int) Math.floor(z), "camera_column", tuning));
                if (full) {
                    for (int distance : new int[]{64, 128, 256, 512}) {
                        for (int side : new int[]{-1, 0, 1}) {
                            double a = Math.toRadians(yaw), lateral = side * distance * .35;
                            int px = (int) Math.floor(
                                x - Math.sin(a) * distance + Math.cos(a) * lateral), pz = (int) Math.floor(
                                z + Math.cos(a) * distance + Math.sin(a) * lateral);
                            points.add(point(sample, px, pz, "ahead_" + distance + "_lateral_" + side, tuning));
                        }
                    }
                }

                data.add("terrain_samples", points);
                return data;
            };
        }).thenApplyAsync(Supplier::get, WORKER);
    }

    private static JsonObject point(TerrainSampler sampler, int x, int z, String role, GenerationSettings tuning) {

        var point = new JsonObject();
        int y = sampler.height(x, z);
        point.addProperty("role", role);
        point.addProperty("x", x);
        point.addProperty("z", z);
        point.addProperty("base_surface_top_face_y", y);
        point.addProperty("predicted_surface_biome", sampler.biome(x, y, z));
        var ruleAt = new DensityFunction.SinglePointContext((x >> 2) << 2, 128, (z >> 2) << 2);
        var climate = sampler.random().sampler();
        if (sampler.generator().getBiomeSource() instanceof SurfaceGeography geography) {
            String natural = geography.naturalSurfaceBiome(x, z, climate);
            point.addProperty("water_surface_natural_biome", natural);
            point.addProperty("water_surface_geography_eligible",
                WaterSurfacePainter.nonMarine(natural));
            String visible = sampler.biome(x, 128, z);
            var water = tuning.surface().ground().water();
            point.addProperty("water_bed_geography_eligible",
                WaterSurfacePainter.geographyEligible(
                    WaterSurfacePainter.nonMarine(natural),
                    geography.forcedSurfaceBiome(), water, visible, true));
            point.addProperty("water_bank_geography_eligible",
                WaterSurfacePainter.geographyEligible(
                    WaterSurfacePainter.nonMarine(natural),
                    geography.forcedSurfaceBiome(), water, visible, false));
            point.addProperty("water_surface_note",
                "Natural geography and per-treatment eligibility reported separately. Explicit Paint bypasses marine exclusion only in single-biome worlds; substrate, coverage and protection checks still apply.");
        }

        var rule = new JsonObject();
        rule.addProperty("quart_block_x", ruleAt.blockX());
        rule.addProperty("quart_block_z", ruleAt.blockZ());
        rule.addProperty("temperature", climate.temperature().compute(ruleAt));
        rule.addProperty("continentalness", climate.continentalness().compute(ruleAt));
        rule.addProperty("erosion", climate.erosion().compute(ruleAt));
        rule.addProperty("nominal_height", 128 + 128 * climate.depth().compute(ruleAt));
        point.add("biome_rule_inputs", rule);
        var signals = sampler.signals(x, y, z);
        point.add("surface_signals", GSON.toJsonTree(signals));
        if (signals.containsKey("dune_raw_normalized")) {
            var dune = new JsonObject();
            double raw = DuneDensity.rawHeight(
                signals.get("dune_raw_normalized"), tuning.simplex().shape(SimplexTuning.Family.ARID).relief());
            dune.addProperty("raw_dune_height", raw);
            dune.addProperty("final_nominal_height", signals.get("final_nominal_height"));
            dune.addProperty("nominal_spacing_blocks", signals.get("dune_nominal_spacing_blocks"));
            dune.addProperty("note",
                "Raw dune height precedes mesa/province, valley, coast and elevation blending; its difference from final height is NOT solely valley lowering. Native block height also includes density interpolation/detail.");
            point.add("dune_diagnostics", dune);
        }

        if (sampler.generator().getBiomeSource() instanceof RtgBiomeSource full && full.complete()) {
            var input = TerrainSignals.sample(climate, ruleAt.blockX(), ruleAt.blockZ());
            var choice = full.choice(climate, ruleAt.blockX(), y, ruleAt.blockZ());
            point.addProperty("arid_region_experiment", full.aridRegions());
            point.addProperty("arid_province_weight", TerrainMasks.aridProvince(input));
            point.addProperty("arid_mesa_weight", TerrainMasks.aridMesa(input));
            point.add("profile_weights", GSON.toJsonTree(TerrainMasks.masks(input)));
            point.addProperty("profile_weights_kind", "Independent influence masks, not normalized weights");
            point.addProperty("dominant_profile", choice.familyName());
            point.addProperty("selected_terrain_family", choice.family());
            point.addProperty("selection_reason", choice.reason());
            var vertical = new JsonObject();
            for (int by : new int[]{-48, 0, 64, 128, 240, 300}) {
                vertical.addProperty(Integer.toString(by), sampler.biome(x, by, z));
            }

            point.add("vertical_biomes", vertical);
        }
        else if (sampler.generator().getBiomeSource() instanceof RtgBiomeSource p && p.active()) {
            var weights = ProfileSignals.weights(signals.get("continentalness"), signals.get("erosion"),
                tuning.coast());
            point.add("profile_weights", GSON.toJsonTree(weights));
            point.addProperty("dominant_profile", weights.dominant());
        }

        var density = new JsonObject();
        for (int h : new int[]{32, 64, 96, 128, 160, 192, 224, 256, 288}) {
            density.addProperty(Integer.toString(h),
                sampler.random().router().finalDensity().compute(new DensityFunction.SinglePointContext(x, h, z)));
        }

        point.add("final_density_by_y", density);
        return point;
    }
}
