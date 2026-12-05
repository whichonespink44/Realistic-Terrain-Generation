package com.whichonespink.rtg.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.world.WorkbenchDataPack;

/**
 * Rebuilds source exports independently of Workbench's incremental Apply operation.
 */
public final class RegenerateDefaults {

    private static final String RESOURCES = "common/src/main/resources/";
    private static final String SNAPSHOT = RESOURCES + "data/rtg/baseline_v1/approved_settings.json";
    private static final String MANIFEST = "gradle/approved-defaults.json";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    private RegenerateDefaults() {

    }

    public static void main(String[] arguments) throws Exception {

        if (arguments.length != 1) {
            throw new IllegalArgumentException("Expected the source checkout path");
        }

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        regenerate(Path.of(arguments[0]));
    }

    public static void regenerate(Path project) throws Exception {

        project = project.toAbsolutePath().normalize();
        Path snapshot = safe(project, SNAPSHOT);
        byte[] settingsBytes = Files.readAllBytes(snapshot);
        GenerationSettings settings = new JsonDocumentFile<GenerationSettings>(GenerationSettings.class,
            8 * 1024 * 1024).read(snapshot);
        Path worldgen = safe(project, RESOURCES + "data/rtg/worldgen");
        Map<String, byte[]> originals = new TreeMap<>();
        originals.put(SNAPSHOT, settingsBytes);
        Path manifest = safe(project, MANIFEST);
        originals.put(MANIFEST, existing(manifest));
        try (var paths = Files.walk(worldgen)) {
            for (Path path : paths.toList()) {
                String name = project.relativize(path).toString().replace('\\', '/');
                safe(project, name);
                if (Files.isRegularFile(path)) {
                    originals.put(name, Files.readAllBytes(path));
                }
            }
        }

        Path temporaryRoot = safe(project, "tmp");
        Files.createDirectories(temporaryRoot);
        Path backup = Files.createTempDirectory(temporaryRoot, "defaults-regeneration-");
        Path staging = backup.resolve("generated-world");
        Files.createDirectories(staging.resolve("rtg"));
        Files.writeString(staging.resolve("rtg/generation-id"), "baseline_v1");
        WorkbenchDataPack.writeSourceResources(staging, settings);
        Path generated = staging.resolve("datapacks/rtg-workbench/data/rtg/worldgen");
        Map<String, byte[]> outputs = new TreeMap<>();
        try (var paths = Files.walk(generated)) {
            for (Path path : paths.toList()) {
                if (!Files.isRegularFile(path)) {
                    continue;
                }

                String name = RESOURCES + "data/rtg/worldgen/"
                    + generated.relativize(path).toString().replace('\\', '/');
                safe(project, name);
                byte[] next = Files.readAllBytes(path);
                byte[] before = originals.get(name);
                // Preserve formatting when the generated JSON is already equivalent.
                if (equivalent(before, next)) {
                    next = before;
                }

                outputs.put(name, next);
                if (!originals.containsKey(name)) {
                    originals.put(name, null);
                }
            }
        }

        JsonObject hashes = new JsonObject();
        hashes.addProperty(SNAPSHOT, hash(settingsBytes));
        for (var entry : outputs.entrySet()) {
            hashes.addProperty(entry.getKey(), hash(entry.getValue()));
        }

        JsonObject rebuilt = new JsonObject();
        rebuilt.add("files", hashes);
        byte[] manifestBytes = (JSON.toJson(rebuilt) + "\n").getBytes(StandardCharsets.UTF_8);
        if (equivalent(originals.get(MANIFEST), manifestBytes)) {
            manifestBytes = originals.get(MANIFEST);
        }

        // Install the manifest last, after all resources have reached their new state.
        Map<String, byte[]> changes = new LinkedHashMap<>();
        for (var entry : outputs.entrySet()) {
            if (!Arrays.equals(originals.get(entry.getKey()), entry.getValue())) {
                changes.put(entry.getKey(), entry.getValue());
            }
        }

        if (!Arrays.equals(originals.get(MANIFEST), manifestBytes)) {
            changes.put(MANIFEST, manifestBytes);
        }

        verify(project, originals);
        if (changes.isEmpty()) {
            System.out.println("Source exports and manifest are already current (" + hashes.size() + " entries).");
            return;
        }

        JsonObject journal = new JsonObject();
        JsonObject files = new JsonObject();
        for (var entry : changes.entrySet()) {
            String name = entry.getKey();
            byte[] before = originals.get(name);
            JsonObject record = new JsonObject();
            record.addProperty("existed", before != null);
            record.addProperty("installedSha256", hash(entry.getValue()));
            files.add(name, record);
            if (before != null) {
                Path copy = safe(backup.resolve("originals"), name);
                Files.createDirectories(copy.getParent());
                Files.write(copy, before);
            }
        }

        journal.add("files", files);
        Files.writeString(backup.resolve("journal.json"), JSON.toJson(journal) + "\n");
        verify(project, originals);
        List<String> installed = new ArrayList<>();
        try {
            for (var entry : changes.entrySet()) {
                Path target = safe(project, entry.getKey());
                if (!Arrays.equals(existing(target), originals.get(entry.getKey()))) {
                    throw new IOException("Source changed during regeneration: " + entry.getKey());
                }

                replace(target, entry.getValue());
                installed.add(entry.getKey());
            }

            for (var entry : outputs.entrySet()) {
                if (!Arrays.equals(Files.readAllBytes(safe(project, entry.getKey())), entry.getValue())) {
                    throw new IOException("Generated resource changed during verification: " + entry.getKey());
                }
            }

            if (!Arrays.equals(Files.readAllBytes(snapshot), settingsBytes)
                || !Arrays.equals(Files.readAllBytes(manifest), manifestBytes)) {
                throw new IOException("Settings or manifest changed during verification");
            }
        }
        catch (Exception failure) {
            for (String name : installed.reversed()) {
                try {
                    Path target = safe(project, name);
                    if (!Arrays.equals(existing(target), changes.get(name))) {
                        throw new IOException("External edit preserved; restore manually: " + name);
                    }

                    byte[] before = originals.get(name);
                    if (before == null) {
                        Files.delete(target);
                    }
                    else {
                        replace(target, before);
                    }
                }
                catch (IOException recovery) {
                    failure.addSuppressed(recovery);
                }
            }

            throw new IOException("Regeneration failed. Recovery files: " + backup, failure);
        }

        Files.writeString(backup.resolve("complete.txt"), "Source exports regenerated. Review the Git diff.\n");
        System.out.println("Regenerated " + outputs.size() + " resources; changed " + changes.size() + " files.");
        System.out.println("Recovery files: " + backup);
        System.out.println("Worlds and authoring settings were not changed. Review the Git diff before committing.");
    }

    private static boolean equivalent(byte[] before, byte[] next) {

        if (before == null) {
            return false;
        }

        try {
            return JsonParser.parseString(new String(before, StandardCharsets.UTF_8))
                .equals(JsonParser.parseString(new String(next, StandardCharsets.UTF_8)));
        }
        catch (RuntimeException invalidJson) {
            return false;
        }
    }

    private static void verify(Path root, Map<String, byte[]> originals) throws IOException {

        for (var entry : originals.entrySet()) {
            if (!Arrays.equals(existing(safe(root, entry.getKey())), entry.getValue())) {
                throw new IOException("Source changed during generation: " + entry.getKey());
            }
        }
    }

    private static byte[] existing(Path path) throws IOException {

        if (Files.exists(path)) {
            return Files.readAllBytes(path);
        }

        return null;
    }

    private static Path safe(Path root, String relative) throws IOException {

        root = root.toAbsolutePath().normalize();
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root)) {
            throw new IOException("Path escapes checkout: " + relative);
        }

        for (Path part = path; part != null; part = part.getParent()) {
            if (Files.isSymbolicLink(part)) {
                throw new IOException("Linked paths are not supported: " + part);
            }
        }

        return path;
    }

    private static void replace(Path target, byte[] bytes) throws IOException {

        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), ".regeneration-", ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String hash(byte[] bytes) throws Exception {

        byte[] normalized = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n")
            .getBytes(StandardCharsets.UTF_8);
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
    }
}
