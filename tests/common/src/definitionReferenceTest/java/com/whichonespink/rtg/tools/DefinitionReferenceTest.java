package com.whichonespink.rtg.tools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.surface.rule.BadlandsStrata;
import com.whichonespink.rtg.surface.water.OceanFloorMaterials;

/**
 * Checks repeatable exports and the mapping from approved settings to documented definition bodies.
 */
public final class DefinitionReferenceTest {

    private DefinitionReferenceTest() {

    }

    public static void main(String[] args) throws Exception {

        Path root = Path.of(args[0]);
        Path output = Path.of(args[1]);
        DefinitionReference.main(args);
        var first = new TreeMap<String, String>();
        try (var paths = Files.walk(output)) {
            for (Path path : paths.toList()) {
                if (Files.isRegularFile(path)) {
                    first.put(output.relativize(path).toString(), Files.readString(path));
                }
            }
        }

        DefinitionReference.main(args);
        for (var entry : first.entrySet()) {
            check(entry.getValue().equals(Files.readString(output.resolve(entry.getKey()))), "Repeatable export");
        }

        var approved = JsonParser.parseString(Files.readString(root.resolve(
            "common/src/main/resources/data/rtg/baseline_v1/approved_settings.json"))).getAsJsonObject();
        check(approved.get("decorations").equals(JsonParser.parseString(
            Files.readString(output.resolve("decoration/settings.json")))), "Decoration values and brush order");
        var gson = new Gson();
        var colours = gson.toJsonTree(gson.fromJson(approved.get("colours"), BiomeColourSettings.class));
        check(colours.equals(JsonParser.parseString(
            Files.readString(output.resolve("colours/settings.json")))), "Colour settings");
        var surface = approved.getAsJsonObject("surface").deepCopy();
        surface.add("mountain", approved.get("mountain"));
        var exported = JsonParser.parseString(Files.readString(output.resolve("surface/settings.json"))).getAsJsonObject();
        check(exported.remove("badlandsStrata").equals(gson.toJsonTree(BadlandsStrata.defaults())), "Badlands strata defaults");
        check(exported.remove("oceanFloor").equals(gson.toJsonTree(OceanFloorMaterials.defaults())), "Ocean material defaults");
        var underground = exported.remove("undergroundRivers").getAsJsonObject().getAsJsonObject("palette");
        var world = gson.fromJson(approved.get("world"), WorldLayoutSettings.class);
        check(underground.get("base").getAsString().equals(world.undergroundRivers().palette().get(0))
                && underground.get("firstPatch").getAsString().equals(world.undergroundRivers().palette().get(1))
                && underground.get("secondPatch").getAsString().equals(world.undergroundRivers().palette().get(2)),
            "Underground palette export preserves authored materials");
        var coastal = exported.remove("coastalCliffs").getAsJsonObject();
        var coast = gson.fromJson(approved.get("coast"), GenerationSettings.CoastSettings.class);
        check(coastal.get("palettes").equals(gson.toJsonTree(coast.palettes())), "Coastal palettes");
        check(coastal.get("surfaces").equals(gson.toJsonTree(coast.cliffs().surfaces())), "Cliff surface mode");
        restoreValues(exported.getAsJsonObject("mountain"));
        for (var entry : exported.getAsJsonObject("rocks").entrySet()) {
            restoreValues(entry.getValue().getAsJsonObject());
        }

        check(surface.equals(exported),
            "Surface and mountain mapping");
        var terrain = JsonParser.parseString(Files.readString(output.resolve("terrain/settings.json"))).getAsJsonObject();
        check(!terrain.has("world") && !terrain.has("mountain") && !terrain.has("decorations"),
            "Terrain domain boundaries");
        check(first.size() == 86, "45 baseline documents, 39 BOP placement documents, index and manifest");
        System.out.println("Definition reference checks passed.");
    }

    private static void restoreValues(JsonObject rock) {

        var controls = rock.getAsJsonObject("values");
        check(controls.size() == RockSurfaceSettings.COUNT, "All named rock controls exported");
        var values = new JsonArray();
        for (int index = 0; index < RockSurfaceSettings.COUNT; index++) {
            values.add(controls.get(RockSurfaceSettings.controlId(index)));
        }

        rock.add("values", values);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
