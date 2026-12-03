package com.whichonespink.rtg.workbench.nursery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;

/**
 * Independent authoring snapshots; recipes only receive their variant values.
 */
public final class TreePresetLibrary {

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path directory;

    public record Preset(int version, String id, String name, TreeBrushSettings.Variant variant, long seed) {

        public Preset {

            if (version != 1 || id == null || !UUID.fromString(id).toString().equals(id)) {
                throw new IllegalArgumentException("Unsupported preset version or ID");
            }

            name = name == null ? "" : name.strip();
            if (name.isEmpty() || name.length() > 100) {
                throw new IllegalArgumentException("Preset name must contain 1 to 100 characters");
            }

            for (int i = 0; i < name.length(); i++) {
                if (Character.isISOControl(name.charAt(i))) {
                    throw new IllegalArgumentException("Preset name contains a control character");
                }
            }

            if (variant == null) {
                throw new IllegalArgumentException("Missing tree settings");
            }

            variant = variant.weight(50);
        }
    }

    public record Entry(String filename, Preset preset, String error) {

    }

    public TreePresetLibrary(Path directory) {

        this.directory = directory.toAbsolutePath().normalize();
    }

    public static TreePresetLibrary forGame(Path game) throws IOException {

        Path root = game.toAbsolutePath().normalize();
        if (System.getProperty("rtg.test.fixture") != null) {
            return new TreePresetLibrary(root.resolve("tree-presets-fixture"));
        }

        while (root != null) {
            if (Files.exists(root.resolve(".git"))
                && Files.isRegularFile(root.resolve("common/src/main/resources/assets/rtg/tree_names.json"))
                && Files.isDirectory(root.resolve("workbench"))) {
                return new TreePresetLibrary(root.resolve("workbench-settings/tree-presets"));
            }

            root = root.getParent();
        }

        throw new IOException("Saved presets require an RTG source authoring profile");
    }

    public List<Entry> entries() throws IOException {

        List<Entry> entries = new ArrayList<>();
        if (!Files.exists(directory)) {
            return entries;
        }

        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                try {
                    Preset preset = read(file);
                    entries.add(new Entry(file.getFileName().toString(), preset, availability(preset.variant())));
                }
                catch (Exception exception) {
                    entries.add(new Entry(file.getFileName().toString(), null, exception.getMessage()));
                }
            }
        }

        entries.sort(Comparator.comparing(TreePresetLibrary::entryName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Entry::filename));
        return List.copyOf(entries);
    }

    private static String entryName(Entry entry) {

        return entry.preset() == null ? entry.filename() : entry.preset().name();
    }

    public static String availability(TreeBrushSettings.Variant variant) {

        try {
            for (TreePalette palette : TreePalette.forTree(variant.generator())) {
                if (palette.id().equals(variant.palette())) {
                    palette.materials(variant.woodBlock(), variant.foliageBlock());
                    return null;
                }
            }

            return "Missing tree palette: " + variant.palette();
        }
        catch (RuntimeException exception) {
            return exception.getMessage();
        }
    }

    private Preset read(Path file) throws IOException {

        if (Files.size(file) > 65536) {
            throw new IOException("Preset exceeds 64 KiB");
        }

        try {
            Preset preset = JSON.fromJson(Files.readString(file), Preset.class);
            if (preset == null || !file.getFileName().toString().equals(preset.id() + ".json")) {
                throw new IllegalArgumentException("Preset ID does not match filename");
            }

            return preset;
        }
        catch (RuntimeException exception) {
            throw new IOException("Invalid preset: " + file.getFileName(), exception);
        }
    }

    public Preset create(String name, TreeBrushSettings.Variant variant, long seed) throws IOException {

        Preset preset = new Preset(1, UUID.randomUUID().toString(), name, variant, seed);
        write(preset, null);
        return preset;
    }

    public Preset update(Preset original, String name, TreeBrushSettings.Variant variant, long seed) throws IOException {

        Preset preset = new Preset(1, original.id(), name, variant, seed);
        write(preset, original);
        return preset;
    }

    public void delete(Preset original) throws IOException {

        Path file = directory.resolve(original.id() + ".json");
        unchanged(file, original);
        Files.delete(file);
    }

    private void unchanged(Path file, Preset original) throws IOException {

        if (!read(file).equals(original)) {
            throw new IOException("Preset changed on disk; reopen it before saving");
        }
    }

    private void write(Preset preset, Preset original) throws IOException {

        Files.createDirectories(directory);
        Path target = directory.resolve(preset.id() + ".json");
        if (original != null) {
            unchanged(target, original);
        }
        else if (Files.exists(target)) {
            throw new IOException("Preset ID already exists");
        }

        Path temporary = Files.createTempFile(directory, "preset-", ".tmp");
        try {
            Files.writeString(temporary, JSON.toJson(preset) + "\n");
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }
}
