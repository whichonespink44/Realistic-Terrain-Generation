package com.whichonespink.rtg.workbench.map;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import javax.imageio.ImageIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Writes a sampled map as a PNG, sample CSV and metadata in a new export directory.
 *
 * <p>The caller supplies the map, view, slice and settings identity. Export uses that snapshot
 * without resampling terrain or changing the world. Selection, waypoint and chunk-coverage
 * overlays aren't included in the image.</p>
 */
public final class MapExport {

    public static Path write(Path directory, BiomeMapData map, MapTerrain.View view, long seed,
                             String settings) throws Exception {

        return write(directory, map, view, seed, settings, MapSlice.SURFACE);
    }

    public static Path write(Path directory, BiomeMapData map, MapTerrain.View view, long seed, String settings,
                             MapSlice slice) throws Exception {

        Files.createDirectories(directory);
        Path folder = Files.createTempDirectory(directory, "map-" + seed + "-");
        var image = new BufferedImage(map.size(), map.size(), BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < map.size(); z++) {
            for (int x = 0; x < map.size(); x++) {
                image.setRGB(x, z, slice.colour(map, x, z, view));
            }
        }

        if (!ImageIO.write(image, "png", folder.resolve("map.png").toFile())) {
            throw new IOException("PNG writer unavailable");
        }

        try (var writer = Files.newBufferedWriter(folder.resolve("samples.csv"), StandardCharsets.UTF_8)) {
            writer.write("x,z,biome,estimated_ground_y,terrain_family,sample_y\n");
            for (int z = 0; z < map.size(); z++) {
                for (int x = 0; x < map.size(); x++) {
                    writer.write(
                        map.x(x) + "," + map.z(z) + "," + map.biome(x, z) + "," + map.height(x, z) + "," + map.family(x,
                            z).name() + "," + slice.y() + "\n");
                }
            }
        }

        var meta = new JsonObject();
        meta.addProperty("formatVersion", 2);
        meta.addProperty("layer", slice.underground() ? "UNDERGROUND" : "SURFACE");
        meta.addProperty("sampleY", slice.y());
        meta.addProperty("biomeMethod",
            "Biome assignments at sampleY; includes solid rock and air, not traversable cave volume");
        meta.addProperty("seed", Long.toString(seed));
        meta.addProperty("centreX", map.centreX());
        meta.addProperty("centreZ", map.centreZ());
        meta.addProperty("spanBlocks", map.span());
        meta.addProperty("samplesPerSide", map.size());
        meta.addProperty("spacingBlocks", map.span() / (double) map.size());
        meta.addProperty("samplingGridBlocks", MapTileCache.spacing(map.span(), map.size()));
        meta.addProperty("view", view.name());
        meta.addProperty("orientation",
            "North at top; east at right; sample coordinates snapped to fixed world-grid cell centres");
        meta.addProperty("heightMethod",
            "128 + 128 * climate sampler depth at Y128, quart-aligned; estimated ground/seabed, not water surface or final blocks");
        meta.addProperty("terrainMethod",
            "Dominant approximate blend contribution; excludes bank min-height effects and final density detail");
        meta.addProperty("imageNote",
            "Unfiltered map, without selection, waypoint or loaded-chunk overlays; biome colours are map swatches, not game tint colours");
        meta.addProperty("createdUtc", Instant.now().toString());
        meta.add("appliedSettings", JsonParser.parseString(settings));
        meta.add("biomeSampleCounts", new Gson().toJsonTree(map.counts()));
        var palette = new JsonObject();
        for (String id : map.counts().keySet()) {
            palette.addProperty(id, String.format("#%06X", slice.biomeColour(id) & 0xFFFFFF));
        }

        meta.add("biomePalette", palette);
        var terrain = new JsonObject();
        for (var f : MapTerrain.Family.values()) {
            terrain.addProperty(f.name(), String.format("#%06X", f.colour & 0xFFFFFF));
        }

        meta.add("terrainPalette", terrain);
        meta.addProperty("elevationLegend",
            "Y -64 deep navy, 0 blue, 40 blue, 63 green (sea level), 85 green, 120 tan, 160 brown, 220 grey, 320 white; fixed linear colour stops");
        Files.writeString(folder.resolve("metadata.json"), new GsonBuilder().setPrettyPrinting().create().toJson(meta),
            StandardCharsets.UTF_8);
        return folder;
    }
}
