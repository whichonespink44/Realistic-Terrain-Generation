package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.google.gson.JsonObject;

public final class GenerationPoliciesTest {

    private GenerationPoliciesTest() {

    }

    public static void run(Path directory) throws IOException {

        GenerationPolicies friendly = GenerationPolicies.gameplayFriendly();
        GenerationPolicies director = GenerationPolicies.directorsCut();
        require(GenerationPolicies.fromDefaults(WorldgenSettings.defaults()).equals(friendly), "Shipped defaults");
        var fresh = WorldgenSettings.load(directory.resolve("fresh-preset-defaults.json5"));
        require(GenerationPolicies.fromDefaults(fresh.settings()).equals(friendly), "Fresh file defaults");
        for (var setting : ConfigSettings.ALL) {
            if (setting.category().equals("generation")) {
                require(setting.defaultValue().equals(friendly.toJson().getAsJsonObject(setting.path().getFirst())
                    .get(setting.path().getLast())), "Reset agrees with Gameplay-friendly: " + setting.key());
            }
        }

        require(GenerationPreset.identify(friendly) == GenerationPreset.GAMEPLAY_FRIENDLY, "Friendly identity");
        require(GenerationPreset.identify(director) == GenerationPreset.DIRECTORS_CUT, "Director identity");
        verifyRegionalIndependence(directory, friendly, director);
        JsonObject changed = friendly.toJson();
        changed.getAsJsonObject("features").addProperty("suppress_sand_disks", false);
        GenerationPolicies custom = GenerationPolicies.fromJson(changed);
        require(GenerationPreset.identify(custom) == GenerationPreset.CUSTOM, "Custom identity");
        require(!friendly.toJson().has("world_creation") && !friendly.toJson().has("biome_exclusions"),
            "Presets must not include layout or exclusions");
        int differences = 0;
        for (var section : friendly.toJson().entrySet()) {
            for (var field : section.getValue().getAsJsonObject().entrySet()) {
                if (!field.getValue().equals(director.toJson().getAsJsonObject(section.getKey()).get(field.getKey()))) {
                    differences++;
                }
            }
        }

        require(differences == 5, "Exactly five agreed preset differences");
        require(friendly.protectSurfaceFromRavines() && director.protectSurfaceFromRavines(), "Ravine protection");
        require(!friendly.features().protectSurfaceFromCarvers() && director.features().protectSurfaceFromCarvers(),
            "Cave entrance policy");
        require(GenerationPolicies.fromJson(new JsonObject()).equals(friendly), "Missing values use shipped defaults");
        Path worldA = directory.resolve("world-a");
        Path worldB = directory.resolve("world-b");
        WorldGenerationFile active = WorldGenerationFile.load(worldA, director);
        require(WorldGenerationFile.load(worldB, friendly).policies().equals(friendly), "Independent world B");
        require(WorldGenerationFile.load(worldA, friendly).policies().equals(director),
            "Global changes cannot alter A");
        String originalRevision = active.revision();
        active.save(custom);
        require(!originalRevision.equals(WorldGenerationFile.load(worldA, friendly).revision()),
            "Save revision changes");
        require(active.policies().equals(director), "Saving must not mutate active settings");
        require(WorldGenerationFile.load(worldA, friendly).policies().equals(custom),
            "Reopening adopts saved settings");
        boolean staleRejected = false;
        try {
            active.save(friendly);
        }
        catch (IOException expected) {
            staleRejected = true;
        }

        require(staleRejected, "Stale saves must be rejected");
        Path file = worldA.resolve("rtg/generation.json5");
        String annotated = "// Keep this comment\n" + Files.readString(file);
        String beforeComment = WorldGenerationFile.load(worldA, friendly).revision();
        Files.writeString(file, annotated);
        require(!beforeComment.equals(WorldGenerationFile.load(worldA, friendly).revision()),
            "Comment edits conflict too");
        WorldGenerationFile.load(worldA, friendly).save(director);
        require(Files.readString(file).startsWith("// Keep this comment"), "Preserve comments");
        String[] invalid = {
            "{ broken",
            "{schema_version: 99}",
            "{schema_version: 1, features: false}",
            "{schema_version: 1, features: {suppress_sand_disks: 'true'}}"
        };
        for (String text : invalid) {
            Files.writeString(file, text);
            boolean rejected = false;
            try {
                WorldGenerationFile.load(worldA, friendly);
            }
            catch (IOException expected) {
                rejected = true;
            }

            require(rejected, "Reject invalid saved choices");
            require(Files.readString(file).equals(text), "Never overwrite invalid saved choices");
        }
    }

    private static void verifyRegionalIndependence(Path directory, GenerationPolicies friendly,
                                                   GenerationPolicies director) throws IOException {

        RegionalSettings regions = new RegionalSettings(2, .3, Map.of(
            "minecraft:forest", new RegionalSettings.Override(null, .35),
            "minecraft:plains", new RegionalSettings.Override(.5, null)));
        JsonObject values = friendly.toJson();
        values.add("regional_biomes", regions.toJson());
        GenerationPolicies initial = GenerationPolicies.fromJson(values);
        require(!initial.equals(friendly), "Regional edits remain detectable");
        require(GenerationPreset.identify(initial) == GenerationPreset.GAMEPLAY_FRIENDLY, "Regional friendly identity");

        GenerationPolicies switched = GenerationPreset.DIRECTORS_CUT.applyTo(initial);
        JsonObject expected = director.toJson();
        expected.add("regional_biomes", regions.toJson());
        require(switched.equals(GenerationPolicies.fromJson(expected)), "Only restrictions change");
        require(GenerationPreset.identify(switched) == GenerationPreset.DIRECTORS_CUT, "Regional director identity");

        Path world = directory.resolve("regional-preset");
        WorldGenerationFile.load(world, friendly).save(switched);
        GenerationPolicies saved = WorldGenerationFile.load(world, friendly).policies();
        require(saved.equals(switched), "Regional overrides survive save and reopen");
        expected.getAsJsonObject("features").addProperty("suppress_sand_disks", false);
        GenerationPolicies custom = GenerationPolicies.fromJson(expected);
        require(GenerationPreset.identify(custom) == GenerationPreset.CUSTOM, "Custom restrictions with regions");
        require(GenerationPreset.GAMEPLAY_FRIENDLY.applyTo(custom).equals(initial), "Restore friendly with overrides");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
