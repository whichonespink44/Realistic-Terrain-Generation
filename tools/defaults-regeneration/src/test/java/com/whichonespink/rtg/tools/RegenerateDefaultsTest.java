package com.whichonespink.rtg.tools;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Exercises full regeneration in a separate source checkout and JVM.
 */
public final class RegenerateDefaultsTest {

    private static final String RESOURCES = "common/src/main/resources";
    private static final String SNAPSHOT = RESOURCES + "/data/rtg/baseline_v1/approved_settings.json";
    private static final String MANIFEST = "gradle/approved-defaults.json";
    private static final String NOISE_SETTINGS = RESOURCES + "/data/rtg/worldgen/noise_settings/baseline_v1/terrain.json";

    public static void main(String[] arguments) throws Exception {

        Path project = Path.of("").toAbsolutePath();
        Path parent = project.resolve("build/defaults-regeneration-tests");
        Files.createDirectories(parent);
        Path fixture = Files.createTempDirectory(parent, "source-");
        Path resources = project.resolve(RESOURCES);
        try (var paths = Files.walk(resources)) {
            for (Path source : paths.toList()) {
                if (Files.isRegularFile(source)) {
                    Path target = fixture.resolve(project.relativize(source));
                    Files.createDirectories(target.getParent());
                    Files.copy(source, target);
                }
            }
        }

        Files.createDirectories(fixture.resolve("gradle"));
        Files.copy(project.resolve(MANIFEST), fixture.resolve(MANIFEST));
        var approved = JsonParser.parseString(Files.readString(project.resolve(MANIFEST))).getAsJsonObject()
            .getAsJsonObject("files").keySet();
        Map<String, byte[]> checkout = capture(fixture);
        for (String path : checkout.keySet()) {
            String name = path.replace(File.separatorChar, '/');
            if (name.startsWith(RESOURCES + "/data/rtg/worldgen/noise/surface/") && name.endsWith(".json")) {
                check(approved.contains(name), "Unlisted generated surface noise: " + name);
            }
        }

        run(fixture, true);
        same(checkout, capture(fixture), "Fresh source checkout regenerates without changes");
        verifyManifest(fixture, approved);

        Files.writeString(fixture.resolve(MANIFEST), "not valid JSON");
        Files.writeString(fixture.resolve(NOISE_SETTINGS), "{ \"directOutputEdit\": true }");
        byte[] snapshot = Files.readAllBytes(fixture.resolve(SNAPSHOT));
        Path untouched = fixture.resolve("run-fabric-workbench/saves/KEEP/level.dat");
        Files.createDirectories(untouched.getParent());
        Files.writeString(untouched, "world must not change");
        Path unrelated = fixture.resolve(RESOURCES + "/data/rtg/worldgen/noise/unrelated.json");
        Files.writeString(unrelated, "{\"amplitudes\": [1.0], \"firstOctave\": -3}");

        run(fixture, true);
        verifyManifest(fixture, approved);
        check(Arrays.equals(snapshot, Files.readAllBytes(fixture.resolve(SNAPSHOT))), "Settings preserved");
        check(Files.readString(untouched).equals("world must not change"), "World preserved");
        check(Files.readString(unrelated).contains("firstOctave"), "Unrelated resource preserved");
        check(JsonParser.parseString(Files.readString(fixture.resolve(NOISE_SETTINGS))).getAsJsonObject()
            .has("noise_router"), "Direct generated edits replaced");
        try (var paths = Files.walk(fixture.resolve("tmp"))) {
            boolean found = false;
            for (Path file : paths.toList()) {
                if (file.toString().endsWith(
                    "originals" + File.separator + MANIFEST.replace('/', File.separatorChar))) {
                    found = Files.readString(file).equals("not valid JSON");
                }
            }

            check(found, "Invalid original manifest backed up");
        }

        Map<String, byte[]> first = capture(fixture);
        run(fixture, true);
        same(first, capture(fixture), "Second run is byte-identical");
        Files.delete(fixture.resolve(MANIFEST));
        run(fixture, true);
        same(first, capture(fixture), "Missing manifest reconstructed completely");
        Files.writeString(fixture.resolve(MANIFEST), "{\"files\":{}}");
        run(fixture, true);
        same(first, capture(fixture), "Empty manifest reconstructed completely");

        Path template = fixture.resolve(RESOURCES + "/terrain-baseline/noise-settings.json");
        JsonObject changed = JsonParser.parseString(Files.readString(template)).getAsJsonObject();
        int sea = changed.get("sea_level").getAsInt() + 1;
        changed.addProperty("sea_level", sea);
        Files.writeString(template, changed.toString());
        run(fixture, true);
        verifyManifest(fixture, approved);
        JsonObject exported = JsonParser.parseString(
            Files.readString(fixture.resolve(NOISE_SETTINGS))).getAsJsonObject();
        check(exported.get("sea_level").getAsInt() == sea, "Template-only edit reaches generated resources");
        check(Arrays.equals(snapshot, Files.readAllBytes(fixture.resolve(SNAPSHOT))),
            "Template edit leaves settings intact");
        check(Files.readString(template).equals(changed.toString()), "Template is not rewritten");
        Files.writeString(fixture.resolve(SNAPSHOT), "invalid settings");
        Map<String, byte[]> beforeFailure = capture(fixture);
        run(fixture, false);
        same(beforeFailure, capture(fixture), "Invalid input fails before source writes");
        System.out.println("Defaults regeneration checks passed. Fixture: " + fixture);
    }

    private static void run(Path fixture, boolean success) throws Exception {

        String executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = fixture.resolve(RESOURCES) + File.pathSeparator + System.getProperty("java.class.path");
        Path log = Files.createTempFile(fixture, "regenerate-", ".log");
        Process process = new ProcessBuilder(executable, "-cp", classpath, RegenerateDefaults.class.getName(),
            fixture.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        int exit = process.waitFor();
        if ((exit == 0) != success) {
            throw new AssertionError("Unexpected exit " + exit + ": " + Files.readString(log));
        }
    }

    private static void verifyManifest(Path fixture, Set<String> approved) throws Exception {

        JsonObject hashes = JsonParser.parseString(Files.readString(fixture.resolve(MANIFEST))).getAsJsonObject()
            .getAsJsonObject("files");
        check(hashes.keySet().equals(approved), "Regenerated file list matches approved defaults");
        check(hashes.has(SNAPSHOT) && hashes.has(NOISE_SETTINGS), "Settings and generator are covered");
        for (String name : hashes.keySet()) {
            byte[] normalized = Files.readString(fixture.resolve(name)).replace("\r\n", "\n")
                .getBytes(StandardCharsets.UTF_8);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
            check(hash.equals(hashes.get(name).getAsString()), "Hash matches " + name);
        }

        JsonObject settings = JsonParser.parseString(Files.readString(fixture.resolve(SNAPSHOT))).getAsJsonObject();
        JsonObject features = JsonParser.parseString(Files.readString(fixture.resolve(RESOURCES
            + "/data/rtg/worldgen/configured_feature/baseline_v1/decoration_recipe.json"))).getAsJsonObject();
        JsonObject regions = JsonParser.parseString(Files.readString(fixture.resolve(RESOURCES
            + "/data/rtg/worldgen/configured_feature/baseline_v1/regional_biomes.json"))).getAsJsonObject();
        check(settings.get("regions").equals(regions.get("config")), "Settings and exported regions agree");
        check(settings.get("decorations").equals(features.get("config")), "Settings and exported recipes agree");
    }

    private static Map<String, byte[]> capture(Path fixture) throws Exception {

        Map<String, byte[]> result = new TreeMap<>();
        try (var paths = Files.walk(fixture.resolve(RESOURCES))) {
            for (Path path : paths.toList()) {
                if (Files.isRegularFile(path)) {
                    result.put(fixture.relativize(path).toString(), Files.readAllBytes(path));
                }
            }
        }

        result.put(MANIFEST, Files.readAllBytes(fixture.resolve(MANIFEST)));
        return result;
    }

    private static void same(Map<String, byte[]> before, Map<String, byte[]> after, String message) {

        check(before.keySet().equals(after.keySet()), message);
        for (String name : before.keySet()) {
            check(Arrays.equals(before.get(name), after.get(name)), message + ": " + name);
        }
    }

    private static void check(boolean value, String message) {

        if (!value) {
            throw new AssertionError(message);
        }
    }
}
