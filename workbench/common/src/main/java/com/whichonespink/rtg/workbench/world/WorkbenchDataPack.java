package com.whichonespink.rtg.workbench.world;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.util.InclusiveRange;

import com.whichonespink.pinklib.io.AtomicFileWriter;
import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.colour.GrassColourBook;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.rock.RockSurfaceRules;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.terrain.TerrainFunctions;
import com.whichonespink.rtg.terrain.TerrainResources;
import com.whichonespink.rtg.terrain.TerrainSettingsBuilder;

/**
 * Writes the per-world data pack generated from Workbench's authoring settings.
 *
 * <p>Terrain builders supply density functions and noise settings. Surface, grass-colour
 * and decoration settings are encoded as configured features. A separate settings snapshot
 * records what was installed for later reads by WorldSettingsSnapshot.</p>
 *
 * <p>Worlds with a generation identity use the baseline resource namespace. Density-function
 * references are remapped with it, while noise parameter IDs remain shared. This class writes
 * resources but doesn't close the world, clear chunks or reopen it.</p>
 */
public final class WorkbenchDataPack {

    public static final String ID = "file/rtg-workbench";

    public static void install(Path root, GenerationSettings terrain) throws IOException {

        writePack(root, terrain, true);
    }

    public static void writeSourceResources(Path root, GenerationSettings terrain) throws IOException {

        writePack(root, terrain, false);
    }

    private static void writePack(Path root, GenerationSettings terrain, boolean metadata) throws IOException {

        Path pack = root.resolve("datapacks/rtg-workbench");
        if (metadata) {
            var meta = new JsonObject();
            meta.add("pack", PackMetadataSection.SERVER_TYPE.codec().encodeStart(JsonOps.INSTANCE,
                new PackMetadataSection(Component.literal("RTG terrain workbench"), new InclusiveRange<>(
                    SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA)))).getOrThrow());
            write(root, pack.resolve("pack.mcmeta"), meta);
        }

        for (var entry : TerrainFunctions.build(terrain).entrySet()) {
            write(root, pack.resolve("data/rtg/worldgen/density_function/terrain/" + entry.getKey() + ".json"),
                entry.getValue());
        }

        for (var family : SimplexTuning.Family.values()) {
            if (!terrain.complete() || terrain.simplex().shape(family).strength() == 0) {
                Path stale = pack.resolve(
                    "data/rtg/worldgen/density_function/terrain/complete/opensimplex_" + family.id() + ".json");
                validatePath(root, stale);
                Files.deleteIfExists(stale);
            }
        }

        if (terrain.customTerrain()) {
            for (var entry : TerrainResources.terrainNoises().entrySet()) {
                write(root, pack.resolve("data/rtg/worldgen/noise/" + entry.getKey() + ".json"), entry.getValue());
            }
        }

        write(root, pack.resolve("data/rtg/worldgen/noise_settings/terrain.json"),
            TerrainSettingsBuilder.build(terrain));
        for (var entry : RockSurfaceRules.noises(terrain.mountain(), terrain.surface().rocks()).entrySet()) {
            write(root, pack.resolve("data/rtg/worldgen/noise/" + entry.getKey() + ".json"), entry.getValue());
        }

        var grassFeature = new JsonObject();
        grassFeature.addProperty("type", "rtg:grass_colour_variation");
        grassFeature.add("config",
            GrassColourBook.CODEC.encodeStart(JsonOps.INSTANCE, terrain.colours().grassVariation()).getOrThrow());
        write(root, pack.resolve("data/rtg/worldgen/configured_feature/grass_colour_variation.json"), grassFeature);

        var surfaceFeature = new JsonObject();
        surfaceFeature.addProperty("type", "rtg:surface_rules");
        surfaceFeature.add("config",
            SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, terrain.surface().ground()).getOrThrow());
        write(root, pack.resolve("data/rtg/worldgen/configured_feature/surface_rules.json"), surfaceFeature);
        var recipeFeature = new JsonObject();
        recipeFeature.addProperty("type", "rtg:decoration_recipe");
        recipeFeature.add("config", RecipeBook.CODEC.encodeStart(JsonOps.INSTANCE, terrain.decorations()).getOrThrow());
        write(root, pack.resolve("data/rtg/worldgen/configured_feature/decoration_recipe.json"), recipeFeature);
        if (!Files.exists(root.resolve("rtg/generation-id"))) {
            for (String biome : BiomeClimateOverrides.TEMPERATE_UPLANDS) {
                write(root, pack.resolve("data/minecraft/worldgen/biome/" + biome + ".json"),
                    climateOverride(biome, terrain.complete()));
            }
        }

        write(root, root.resolve("rtg-workbench/terrain.json"), new Gson().toJsonTree(terrain));
    }

    private static JsonObject climateOverride(String name, boolean complete) throws IOException {

        if (!BiomeClimateOverrides.TEMPERATE_UPLANDS.contains(name)) {
            throw new IllegalArgumentException("Not a climate override: " + name);
        }

        String path = "/data/minecraft/worldgen/biome/" + name + ".json";
        try (var in = WorkbenchDataPack.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Missing installed vanilla biome " + path);
            }

            var json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (complete) {
                json.addProperty("temperature", BiomeClimateOverrides.TEMPERATE_TEMPERATURE);
            }

            return json;
        }
    }

    private static void write(Path root, Path target, JsonElement value) throws IOException {

        if (Files.exists(root.resolve("rtg/generation-id"))) {
            String name = target.toString().replace('\\', '/');
            for (String kind : List.of("density_function", "noise_settings", "configured_feature")) {
                name = name.replace("/data/rtg/worldgen/" + kind + "/", "/data/rtg/worldgen/" + kind + "/baseline_v1/");
            }

            target = Path.of(name);
            value = baselineReferences(value);
        }

        validatePath(root, target);
        AtomicFileWriter.writeUtf8(target, new GsonBuilder().setPrettyPrinting().create().toJson(value));
    }

    private static JsonElement baselineReferences(JsonElement value) {

        if (value.isJsonObject()) {
            var result = new JsonObject();
            for (var entry : value.getAsJsonObject().entrySet()) {

                // Noise parameters keep their shared IDs. Only density functions are namespaced.
                if (entry.getKey().equals("noise") && entry.getValue().isJsonPrimitive()
                    && entry.getValue().getAsJsonPrimitive().isString()) {
                    result.add(entry.getKey(), entry.getValue().deepCopy());
                }
                else {
                    result.add(entry.getKey(), baselineReferences(entry.getValue()));
                }
            }

            return result;
        }

        if (value.isJsonArray()) {
            var result = new JsonArray();
            for (var entry : value.getAsJsonArray()) {
                result.add(baselineReferences(entry));
            }

            return result;
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return new JsonPrimitive(value.getAsString().replace("rtg:terrain/", "rtg:baseline_v1/terrain/"));
        }

        return value.deepCopy();
    }

    private static void validatePath(Path root, Path target) throws IOException {

        root = root.toAbsolutePath().normalize();
        target = target.toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new IOException("Path escapes selected save");
        }

        Path walk = root;
        for (Path part : root.relativize(target)) {
            walk = walk.resolve(part);
            if (Files.isSymbolicLink(walk)) {
                throw new IOException("Linked pack paths are not supported");
            }
        }
    }
}
