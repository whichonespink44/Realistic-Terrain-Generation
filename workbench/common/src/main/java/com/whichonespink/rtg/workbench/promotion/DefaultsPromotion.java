package com.whichonespink.rtg.workbench.promotion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.world.WorkbenchDataPack;

/**
 * Selects applied settings for source defaults without changing the authoring world.
 */
public final class DefaultsPromotion {

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String RESOURCES = "common/src/main/resources/";
    private static final String SNAPSHOT = RESOURCES + "data/rtg/baseline_v1/approved_settings.json";
    private static final String MANIFEST = "gradle/approved-defaults.json";

    public record Change(String id, String label, List<List<String>> paths, String before, String after) {

    }

    public record Review(Path project, JsonObject baseline, JsonObject applied, List<Change> changes,
                         List<Change> missingEntries, Map<String, byte[]> originals) {

    }

    public record Result(List<String> files, Path backup) {

    }

    public static Path project(Path start) throws IOException {

        for (Path candidate = start.toAbsolutePath().normalize(); candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("settings.gradle"))
                && Files.isRegularFile(candidate.resolve(SNAPSHOT))
                && Files.isDirectory(candidate.resolve("workbench/common"))) {
                return candidate;
            }
        }

        throw new IOException("Open Workbench from an RTG source checkout");
    }

    public static Review review(Path project, GenerationSettings applied) throws IOException {

        project = project(project);
        JsonObject baseline = read(project.resolve(SNAPSHOT));
        JsonObject comparable = JSON.toJsonTree(JSON.fromJson(baseline, GenerationSettings.class)).getAsJsonObject();
        JsonObject current = JSON.toJsonTree(applied).getAsJsonObject();
        List<Change> changes = new ArrayList<>();
        List<Change> missingEntries = new ArrayList<>();
        Map<String, List<List<String>>> groups = new LinkedHashMap<>();
        Set<String> fields = new TreeSet<>(comparable.keySet());
        fields.addAll(current.keySet());
        for (String field : fields) {
            if (Set.of("decorations", "regions", "surface", "colours").contains(field)) {
                continue;
            }

            String group = field.equals("world") ? "global/world" : "global/terrain";
            group(groups, group, List.of(field));
        }

        biomePaths(groups, comparable, current, List.of("regions", "biomes"), "regions");
        biomePaths(groups, comparable, current, List.of("decorations", "biomes"), "decorations");
        remainder(groups, comparable, current, List.of("decorations"), Set.of("biomes"), "global/decorations");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "biomes"), "surfaces");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "base"), "surfaces");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "features"), "surfaces");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "steppedSnow"), "surfaces");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "initialSnow"), "surfaces");
        biomePaths(groups, comparable, current, List.of("surface", "ground", "variants"), "surfaces");
        remainder(groups, comparable, current, List.of("surface", "ground"),
            Set.of("biomes", "base", "features", "steppedSnow", "initialSnow", "variants"), "global/surfaces");
        remainder(groups, comparable, current, List.of("surface"), Set.of("ground"),
            "global/surfaces");
        biomePaths(groups, comparable, current, List.of("colours", "biomes"), "colours");
        biomePaths(groups, comparable, current, List.of("colours", "grassVariation", "biomes"), "colours");
        remainder(groups, comparable, current, List.of("colours", "grassVariation"), Set.of("biomes"),
            "global/colours");
        remainder(groups, comparable, current, List.of("colours"), Set.of("biomes", "grassVariation"),
            "global/colours");
        for (Map.Entry<String, List<List<String>>> entry : groups.entrySet()) {
            List<List<String>> edited = new ArrayList<>();
            List<List<String>> missing = new ArrayList<>();
            for (List<String> path : entry.getValue()) {
                JsonElement old = value(comparable, path);
                JsonElement next = value(current, path);
                if (old.equals(next)) {
                    continue;
                }

                if (next.isJsonNull() && !old.isJsonNull()) {
                    missing.add(path);
                }
                else {
                    edited.add(path);
                }
            }

            addChange(changes, entry.getKey(), edited, comparable, current);
            addChange(missingEntries, entry.getKey() + "/missing", missing, comparable, current);
        }

        Map<String, byte[]> originals = new LinkedHashMap<>();
        originals.put(SNAPSHOT, Files.readAllBytes(project.resolve(SNAPSHOT)));
        originals.put(MANIFEST, Files.readAllBytes(project.resolve(MANIFEST)));
        for (String name : read(project.resolve(MANIFEST)).getAsJsonObject("files").keySet()) {
            if (!name.startsWith(RESOURCES)) {
                throw new IOException("Unexpected approved resource: " + name);
            }

            byte[] bytes = Files.readAllBytes(safe(project, name));
            String expected = read(project.resolve(MANIFEST)).getAsJsonObject("files").get(name).getAsString();
            if (!hash(bytes).equals(expected)) {
                throw new IOException("Source defaults fail verification; resolve the existing changes first: " + name);
            }

            originals.put(name, bytes);
        }

        Path worldgen = project.resolve(RESOURCES + "data/rtg/worldgen");
        try (var paths = Files.walk(worldgen)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                String name = project.relativize(path).toString().replace('\\', '/');
                originals.put(name, Files.readAllBytes(safe(project, name)));
            }
        }

        if (!baseline.equals(JsonParser.parseString(new String(originals.get(SNAPSHOT), StandardCharsets.UTF_8)))) {
            throw new IOException("Source defaults changed while comparing; refresh the comparison");
        }

        Review review = new Review(project, baseline, current, List.copyOf(changes), List.copyOf(missingEntries),
            originals);
        verify(review);
        return review;
    }

    private static void addChange(List<Change> changes, String id, List<List<String>> paths,
                                  JsonObject baseline, JsonObject current) {

        if (paths.isEmpty()) {
            return;
        }

        JsonObject before = new JsonObject();
        JsonObject after = new JsonObject();
        for (List<String> path : paths) {
            before.add(String.join(" / ", path), value(baseline, path).deepCopy());
            after.add(String.join(" / ", path), value(current, path).deepCopy());
        }

        String scope = id.endsWith("/missing") ? id.substring(0, id.length() - "/missing".length()) : id;
        changes.add(new Change(id, label(scope), List.copyOf(paths), JSON.toJson(before), JSON.toJson(after)));
    }

    public static Set<String> changedSelections(Review review) {

        Set<String> result = new LinkedHashSet<>();
        for (Change change : review.changes()) {
            result.add(change.id());
        }

        return result;
    }

    public static JsonObject selected(Review review, Set<String> selected) throws IOException {

        JsonObject result = review.baseline().deepCopy();
        Set<String> remaining = new LinkedHashSet<>(selected);
        List<Change> entries = new ArrayList<>(review.changes());
        entries.addAll(review.missingEntries());
        for (Change change : entries) {
            if (!remaining.remove(change.id())) {
                continue;
            }

            for (List<String> path : change.paths()) {
                put(result, path, value(review.applied(), path));
            }
        }

        if (!remaining.isEmpty()) {
            throw new IOException("Unknown or unchanged selections: " + remaining);
        }

        return result;
    }

    public static synchronized Result promote(Review review, Set<String> selected, GenerationSettings applied)
        throws IOException {

        return promote(review, selected, applied, DefaultsPromotion::replace);
    }

    @FunctionalInterface
    interface SourceWriter {

        void write(Path target, byte[] bytes) throws IOException;
    }

    static synchronized Result promote(Review review, Set<String> selected, GenerationSettings applied,
                                       SourceWriter writer) throws IOException {

        if (!review.applied().equals(JSON.toJsonTree(applied))) {
            throw new IOException("Applied settings changed; refresh the comparison");
        }

        verify(review);
        JsonObject candidate = selected(review, selected);
        if (candidate.equals(review.baseline())) {
            return new Result(List.of(), null);
        }

        Files.createDirectories(review.project().resolve("tmp"));
        Path backup = Files.createTempDirectory(review.project().resolve("tmp"), "defaults-promotion-");
        Path staging = backup.resolve("candidate-world");
        Files.createDirectories(staging.resolve("rtg"));
        Files.writeString(staging.resolve("rtg/generation-id"), "baseline_v1");
        Files.writeString(staging.resolve("candidate.json"), JSON.toJson(candidate));
        GenerationSettings validated = new JsonDocumentFile<GenerationSettings>(GenerationSettings.class,
            8 * 1024 * 1024)
            .read(staging.resolve("candidate.json"));
        WorkbenchDataPack.writeSourceResources(staging, validated);
        Path previous = backup.resolve("baseline-world");
        Files.createDirectories(previous.resolve("rtg"));
        Files.writeString(previous.resolve("rtg/generation-id"), "baseline_v1");
        Files.writeString(previous.resolve("baseline.json"), JSON.toJson(review.baseline()));
        GenerationSettings baselineSettings = new JsonDocumentFile<GenerationSettings>(GenerationSettings.class,
            8 * 1024 * 1024).read(previous.resolve("baseline.json"));
        WorkbenchDataPack.writeSourceResources(previous, baselineSettings);
        Map<String, byte[]> changes = new LinkedHashMap<>();
        changes.put(SNAPSHOT, encoded(candidate, review.baseline()));
        Path generated = staging.resolve("datapacks/rtg-workbench/data/rtg/worldgen");
        try (var paths = Files.walk(generated)) {
            for (Path path : paths.filter(Files::isRegularFile).sorted().toList()) {
                String name = RESOURCES + "data/rtg/worldgen/" + generated.relativize(path).toString().replace('\\',
                    '/');
                JsonElement next = JsonParser.parseString(Files.readString(path));
                Path oldGenerated = previous.resolve("datapacks/rtg-workbench/data/rtg/worldgen")
                    .resolve(generated.relativize(path));
                if (!Files.isRegularFile(oldGenerated)
                    || !next.equals(JsonParser.parseString(Files.readString(oldGenerated)))) {
                    byte[] original = review.originals().get(name);
                    JsonElement template = JsonNull.INSTANCE;
                    if (original != null) {
                        template = JsonParser.parseString(new String(original, StandardCharsets.UTF_8));
                    }

                    if (Files.isRegularFile(oldGenerated) && !template.isJsonNull()) {
                        JsonElement generatedBefore = JsonParser.parseString(Files.readString(oldGenerated));
                        next = generatedChanges(generatedBefore, next, template);
                    }

                    changes.put(name, encoded(next, template));
                }
            }
        }

        JsonObject manifest = read(review.project().resolve(MANIFEST));
        JsonObject hashes = manifest.getAsJsonObject("files");
        for (Map.Entry<String, byte[]> entry : changes.entrySet()) {
            hashes.addProperty(entry.getKey(), hash(entry.getValue()));
        }

        changes.put(MANIFEST, encoded(manifest));
        Map<String, byte[]> originals = new LinkedHashMap<>(review.originals());
        for (String name : changes.keySet()) {
            Path target = safe(review.project(), name);
            if (!originals.containsKey(name)) {
                if (Files.exists(target)) {
                    throw new IOException("Generated resource was not in the reviewed manifest: " + name);
                }

                originals.put(name, null);
            }
        }

        List<String> unchanged = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : changes.entrySet()) {
            byte[] old = originals.get(entry.getKey());
            if (old != null && JsonParser.parseString(new String(old, StandardCharsets.UTF_8))
                .equals(JsonParser.parseString(new String(entry.getValue(), StandardCharsets.UTF_8)))) {
                unchanged.add(entry.getKey());
            }
        }

        // Keep original formatting for resources whose JSON is unchanged.
        for (String name : unchanged) {
            changes.remove(name);
            if (!name.equals(MANIFEST)) {
                hashes.addProperty(name, hash(originals.get(name)));
            }
        }

        changes.put(MANIFEST, encoded(manifest));
        JsonObject journal = new JsonObject();
        journal.addProperty("created", Instant.now().toString());
        JsonObject files = new JsonObject();
        JsonObject installedHashes = new JsonObject();
        for (String name : changes.keySet()) {
            byte[] old = originals.get(name);
            files.addProperty(name, old != null);
            installedHashes.addProperty(name, hash(changes.get(name)));
            if (old != null) {
                Path copy = safe(backup.resolve("originals"), name);
                Files.createDirectories(copy.getParent());
                Files.write(copy, old);
            }
        }

        journal.add("files", files);
        journal.add("installedHashes", installedHashes);
        Files.write(backup.resolve("journal.json"), encoded(journal));
        verify(review);
        List<String> installed = new ArrayList<>();
        try {
            for (Map.Entry<String, byte[]> entry : changes.entrySet()) {
                Path target = safe(review.project(), entry.getKey());
                byte[] now = Files.exists(target) ? Files.readAllBytes(target) : null;
                if (!Arrays.equals(now, originals.get(entry.getKey()))) {
                    throw new IOException("Source changed during promotion: " + entry.getKey());
                }

                writer.write(target, entry.getValue());
                installed.add(entry.getKey());
            }
        }
        catch (IOException failure) {
            for (String name : installed.reversed()) {
                try {
                    Path target = safe(review.project(), name);
                    if (!Files.isRegularFile(target) || !Arrays.equals(Files.readAllBytes(target), changes.get(name))) {
                        failure.addSuppressed(new IOException("External edit preserved; restore manually: " + name));
                        continue;
                    }

                    byte[] old = originals.get(name);
                    if (old == null) {
                        Files.delete(target);
                    }
                    else {
                        replace(target, old);
                    }
                }
                catch (IOException recoveryFailure) {
                    failure.addSuppressed(recoveryFailure);
                }
            }

            throw new IOException("Promotion failed; recovery files: " + backup, failure);
        }

        Files.writeString(backup.resolve("complete.txt"), "Source updated; review the Git diff before committing.\n");
        return new Result(List.copyOf(installed), backup);
    }

    private static void verify(Review review) throws IOException {

        for (Map.Entry<String, byte[]> entry : review.originals().entrySet()) {
            Path path = safe(review.project(), entry.getKey());
            if (!Files.isRegularFile(path) || !Arrays.equals(entry.getValue(), Files.readAllBytes(path))) {
                throw new IOException("Source defaults changed; refresh the comparison: " + entry.getKey());
            }
        }
    }

    static void replace(Path target, byte[] bytes) throws IOException {

        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), ".promotion-", ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path safe(Path root, String name) throws IOException {

        Path path = root.resolve(name).normalize();
        if (!path.startsWith(root.normalize())) {
            throw new IOException("Path escapes source checkout");
        }

        for (Path part = path; part != null; part = part.getParent()) {
            if (Files.isSymbolicLink(part)) {
                throw new IOException("Linked source paths are not supported");
            }
        }

        return path;
    }

    private static JsonObject read(Path path) throws IOException {

        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static byte[] encoded(JsonElement value) {

        return encoded(value, JsonNull.INSTANCE);
    }

    private static byte[] encoded(JsonElement value, JsonElement template) {

        return (JSON.toJson(ordered(value, template)) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static JsonElement ordered(JsonElement value, JsonElement template) {

        if (value.isJsonObject()) {
            JsonObject source = value.getAsJsonObject();
            JsonObject previous = template.isJsonObject() ? template.getAsJsonObject() : new JsonObject();
            Set<String> names = new LinkedHashSet<>(previous.keySet());
            names.addAll(new TreeSet<>(source.keySet()));
            JsonObject result = new JsonObject();
            for (String name : names) {
                if (source.has(name)) {
                    JsonElement old = previous.has(name) ? previous.get(name) : JsonNull.INSTANCE;
                    result.add(name, ordered(source.get(name), old));
                }
            }

            return result;
        }

        if (value.isJsonArray()) {
            JsonArray result = new JsonArray();
            JsonArray previous = template.isJsonArray() ? template.getAsJsonArray() : new JsonArray();
            int index = 0;
            for (JsonElement element : value.getAsJsonArray()) {
                JsonElement old = index < previous.size() ? previous.get(index) : JsonNull.INSTANCE;
                result.add(ordered(element, old));
                index++;
            }

            return result;
        }

        return value.deepCopy();
    }

    private static String hash(byte[] bytes) {

        try {
            byte[] normalized = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n")
                .getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static JsonElement generatedChanges(JsonElement before, JsonElement next, JsonElement source) {

        if (before.equals(next)) {
            return source.deepCopy();
        }

        if (!before.isJsonObject() || !next.isJsonObject() || !source.isJsonObject()) {
            return next.deepCopy();
        }

        JsonObject result = source.getAsJsonObject().deepCopy();
        Set<String> keys = new TreeSet<>(before.getAsJsonObject().keySet());
        keys.addAll(next.getAsJsonObject().keySet());
        for (String key : keys) {
            JsonElement oldValue = before.getAsJsonObject().get(key);
            JsonElement nextValue = next.getAsJsonObject().get(key);
            if (Objects.equals(oldValue, nextValue)) {
                continue;
            }

            if (nextValue == null) {
                result.remove(key);
            }
            else if (oldValue != null && result.has(key)) {
                result.add(key, generatedChanges(oldValue, nextValue, result.get(key)));
            }
            else {
                result.add(key, nextValue.deepCopy());
            }
        }

        return result;
    }

    private static String label(String id) {

        String[] parts = id.split("/", 2);
        String scope = parts[0].replace("minecraft:", "").replace('_', ' ');
        String category = parts[1].replace('_', ' ');
        return Character.toUpperCase(scope.charAt(0)) + scope.substring(1) + " / "
            + Character.toUpperCase(category.charAt(0)) + category.substring(1);
    }

    private static void group(Map<String, List<List<String>>> groups, String id, List<String> path) {

        groups.computeIfAbsent(id, DefaultsPromotion::paths).add(path);
    }

    private static List<List<String>> paths(String ignored) {

        return new ArrayList<>();
    }

    private static JsonElement value(JsonObject root, List<String> path) {

        JsonElement value = root;
        for (String key : path) {
            if (!value.isJsonObject() || !value.getAsJsonObject().has(key)) {
                return JsonNull.INSTANCE;
            }

            value = value.getAsJsonObject().get(key);
        }

        return value;
    }

    private static void put(JsonObject root, List<String> path, JsonElement value) {

        JsonObject parent = root;
        for (int index = 0; index < path.size() - 1; index++) {
            String key = path.get(index);
            if (!parent.has(key)) {
                parent.add(key, new JsonObject());
            }

            parent = parent.getAsJsonObject(key);
        }

        String key = path.getLast();
        if (value.isJsonNull()) {
            parent.remove(key);
            if (parent.size() == 0 && path.size() == 4 && path.get(0).equals("surface")
                && path.get(1).equals("ground") && path.get(2).equals("variants")) {
                root.getAsJsonObject("surface").getAsJsonObject("ground").remove("variants");
            }
        }
        else {
            parent.add(key, value.deepCopy());
        }
    }

    private static Set<String> keys(JsonObject first, JsonObject second, List<String> path) {

        Set<String> result = new TreeSet<>();
        for (JsonObject root : List.of(first, second)) {
            JsonElement value = value(root, path);
            if (value.isJsonObject()) {
                result.addAll(value.getAsJsonObject().keySet());
            }
        }

        return result;
    }

    private static void biomePaths(Map<String, List<List<String>>> groups, JsonObject first, JsonObject second,
                                   List<String> path, String category) {

        for (String biome : keys(first, second, path)) {
            List<String> child = new ArrayList<>(path);
            child.add(biome);
            group(groups, biome + "/" + category, child);
        }
    }

    private static void remainder(Map<String, List<List<String>>> groups, JsonObject first, JsonObject second,
                                  List<String> path, Set<String> excluded, String id) {

        for (String key : keys(first, second, path)) {
            if (!excluded.contains(key)) {
                List<String> child = new ArrayList<>(path);
                child.add(key);
                group(groups, id, child);
            }
        }
    }

    private DefaultsPromotion() {

    }
}
