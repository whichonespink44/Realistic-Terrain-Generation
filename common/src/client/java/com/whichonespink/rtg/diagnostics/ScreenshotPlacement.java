package com.whichonespink.rtg.diagnostics;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Records placement diagnostics for the player's surface column and the block under the camera ray.
 *
 * <p>Targets are captured from the client world. Server observations use already loaded chunks and skip
 * zoomed biome lookup when neighbouring chunks aren't available. The raw biome sample uses Minecraft's
 * four-block biome grid.
 *
 * <p>A separate trace step compares those observations with the private terrain sampler's predicted biome
 * and RTG placement decisions. Predictions don't replace the observed blocks or biomes in the report.
 */
public final class ScreenshotPlacement {

    public record Targets(BlockPos player, BlockPos lookedAt) {

    }

    public static Targets capture(Minecraft client) {

        var camera = client.gameRenderer.mainCamera();
        var from = camera.position();
        var to = from.add(Vec3.directionFromRotation(camera.xRot(), camera.yRot()).scale(256));

        // ClientLevel only contains received chunks. This cannot trigger server generation.
        var hit = client.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
        return new Targets(client.player.blockPosition().immutable(), hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().immutable() : null);
    }

    public static JsonObject observe(ServerLevel level, Targets targets) {

        var report = new JsonObject();
        report.addProperty("raycast_range_blocks", 256);
        report.addProperty("raycast_note", "Camera block-outline raycast, ignores fluids and entities; may hit foliage. Only loaded blocks are observed.");
        var points = new JsonArray();
        report.add("points", points);
        observe(level, targets.player(), true, "player_surface_column", points);
        if (targets.lookedAt() != null) {
            observe(level, targets.lookedAt(), false, "looked_at_block", points);
        }
        else {
            report.addProperty("target_status", "No block hit within 256 blocks in the loaded client world");
        }

        return report;
    }

    private static void observe(ServerLevel level, BlockPos position, boolean surface, String role, JsonArray points) {

        var point = new JsonObject();
        points.add(point);
        point.addProperty("role", role);
        point.addProperty("x", position.getX());
        point.addProperty("z", position.getZ());
        var chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        if (chunk == null) {
            point.addProperty("status", "chunk_not_loaded");
            return;
        }

        if (surface) {
            position = new BlockPos(position.getX(), chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, position.getX() & 15, position.getZ() & 15), position.getZ());
        }

        point.addProperty("y", position.getY());
        point.addProperty("status", "loaded");
        point.addProperty("actual_block", chunk.getBlockState(position).toString());
        point.addProperty("actual_quart_biome", chunk.getNoiseBiome(position.getX() >> 2, position.getY() >> 2, position.getZ() >> 2).unwrapKey().orElseThrow().identifier().toString());

        // Native biome zoom may consult an adjacent chunk. Never load one for a screenshot.
        boolean neighboursLoaded = true;
        for (int dx : new int[]{-4, 4}) {
            for (int dz : new int[]{-4, 4}) {
                if (level.getChunkSource().getChunkNow((position.getX() + dx) >> 4, (position.getZ() + dz) >> 4) == null) {
                    neighboursLoaded = false;
                }
            }
        }

        if (neighboursLoaded) {
            point.addProperty("actual_biome", level.getBiome(position).unwrapKey().orElseThrow().identifier().toString());
        }
        else {
            point.addProperty("actual_biome_status", "Native boundary lookup skipped: neighbouring chunk not loaded; raw quart biome supplied");
        }
    }

    public static void trace(JsonObject report, TerrainSampler sampler) {

        if (!(sampler.generator().getBiomeSource() instanceof RtgBiomeSource source) || !source.active() || !source.complete()) {
            report.addProperty("trace_status", "RTG complete placement is not active");
            return;
        }

        for (var value : report.getAsJsonArray("points")) {
            var point = value.getAsJsonObject();
            if (!point.has("y")) {
                continue;
            }

            int x = point.get("x").getAsInt(), y = point.get("y").getAsInt(), z = point.get("z").getAsInt();
            try {
                point.addProperty("predicted_quart_biome", sampler.biome(x, y, z));
                point.add("placement_trace", source.placementTrace(sampler.random().sampler(), x, y, z));
            }
            catch (Exception exception) {
                point.addProperty("trace_error", exception.toString());
            }
        }
    }
}
