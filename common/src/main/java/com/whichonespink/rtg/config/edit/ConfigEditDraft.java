package com.whichonespink.rtg.config.edit;

import com.whichonespink.rtg.config.json5.Json5Document;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Tracks unsaved value changes against a JSON5 baseline and merges them with the latest document.
 *
 * <p>Conflict checks compare decoded values rather than formatting. Unrelated external edits survive, while
 * competing changes to the same path require a choice. Biome exclusion arrays have a separate membership
 * merge so independent additions and removals can coexist.
 *
 * <p>Preparing a merge never writes a file. Any conflict keeps the whole result ineligible for saving.
 * The owner accepts a new baseline only after a successful save or an explicit discard.
 */
public final class ConfigEditDraft {

    private JsonObject baseline;
    private final Set<List<String>> biomeSets = new HashSet<>();
    private final Map<List<String>, JsonObject> resolutions = new LinkedHashMap<>();
    private final Map<List<String>, JsonElement> edits = new LinkedHashMap<>();

    public ConfigEditDraft(Json5Document original) {

        baseline = original.values();
    }

    public void set(List<String> path, JsonElement value) {

        List<String> key = List.copyOf(path);
        if (key.isEmpty()) {
            throw new IllegalArgumentException("A setting path must not be empty");
        }

        for (List<String> existing : edits.keySet()) {
            if (!existing.equals(key) && overlaps(existing, key)) {
                throw new IllegalArgumentException("Overlapping setting paths: " + existing + " and " + key);
            }
        }

        if (Objects.equals(read(resolutions.getOrDefault(key, baseline), key), value)) {
            edits.remove(key);
        }
        else {
            edits.put(key, value == null ? null : value.deepCopy());
        }
    }

    public void setBiomeSet(List<String> path, JsonArray values) {

        set(path, values);
        biomeSets.add(List.copyOf(path));
    }

    private JsonElement mergedValue(List<String> path, JsonElement desired, JsonObject latest) {

        if (!biomeSets.contains(path) || resolutions.containsKey(path)) {
            return desired;
        }

        JsonElement original = read(baseline, path);
        JsonElement current = read(latest, path);
        if (!strings(original) || !strings(current) || !strings(desired)) {
            return desired;
        }

        var before = new HashSet<String>();
        for (JsonElement entry : original.getAsJsonArray()) {
            before.add(biomeId(entry.getAsString()));
        }

        var after = new HashSet<String>();
        for (JsonElement entry : desired.getAsJsonArray()) {
            after.add(biomeId(entry.getAsString()));
        }

        var merged = new LinkedHashSet<String>();
        var present = new HashSet<String>();
        for (JsonElement entry : current.getAsJsonArray()) {
            String id = biomeId(entry.getAsString());
            if (!before.contains(id) || after.contains(id)) {
                merged.add(entry.getAsString());
                present.add(id);
            }
        }

        for (JsonElement entry : desired.getAsJsonArray()) {
            String id = biomeId(entry.getAsString());
            if (!before.contains(id) && present.add(id)) {
                merged.add(entry.getAsString());
            }
        }

        var result = new JsonArray();
        for (String entry : merged) {
            result.add(entry);
        }

        return result;
    }

    private static String biomeId(String id) {

        return id.contains(":") ? id : "minecraft:" + id;
    }

    private static boolean strings(JsonElement value) {

        if (value == null || !value.isJsonArray()) {
            return false;
        }

        for (JsonElement entry : value.getAsJsonArray()) {
            if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
                return false;
            }
        }

        return true;
    }

    public JsonElement value(List<String> path) {

        JsonElement value = edits.get(path);
        if (!edits.containsKey(path)) {
            value = read(resolutions.getOrDefault(path, baseline), path);
        }

        if (value == null) {
            return null;
        }

        return value.deepCopy();
    }

    public JsonObject values() {

        JsonObject result = baseline.deepCopy();
        for (var resolution : resolutions.entrySet()) {
            put(result, resolution.getKey(), read(resolution.getValue(), resolution.getKey()));
        }

        for (var edit : edits.entrySet()) {
            put(result, edit.getKey(), edit.getValue());
        }

        return result;
    }

    private static void put(JsonObject root, List<String> path, JsonElement value) {

        JsonObject object = root;
        for (int index = 0; index < path.size() - 1; index++) {
            String key = path.get(index);
            if (!object.has(key) || !object.get(key).isJsonObject()) {
                object.add(key, new JsonObject());
            }

            object = object.getAsJsonObject(key);
        }

        if (value == null) {
            object.remove(path.getLast());
        }
        else {
            object.add(path.getLast(), value.deepCopy());
        }
    }

    public List<Change> changes() {

        var result = new ArrayList<Change>();
        for (var entry : edits.entrySet()) {
            JsonElement before = read(resolutions.getOrDefault(entry.getKey(), baseline), entry.getKey());
            JsonElement after = entry.getValue();
            result.add(new Change(entry.getKey(), before == null ? null : before.deepCopy(),
                after == null ? null : after.deepCopy()));
        }

        return List.copyOf(result);
    }

    public record Change(List<String> path, JsonElement before, JsonElement after) {

    }

    public boolean isDirty() {

        return !edits.isEmpty();
    }

    public Merge prepare(Json5Document current) throws IOException {

        JsonObject latest = current.values();
        var conflicts = new ArrayList<List<String>>();
        for (var edit : edits.entrySet()) {
            List<String> path = edit.getKey();
            JsonElement saved = read(latest, path);
            if (Objects.equals(saved, edit.getValue())) {
                continue;
            }

            JsonObject expected = resolutions.getOrDefault(path, baseline);
            boolean membershipMerge = biomeSets.contains(path) && strings(saved)
                && strings(read(expected, path)) && strings(edit.getValue()) && !resolutions.containsKey(path);
            if ((!membershipMerge && !Objects.equals(saved, read(expected, path)))
                || changedParent(expected, latest, path)) {
                conflicts.add(path);
            }
        }

        // Never return a partly merged document as eligible for saving.
        if (!conflicts.isEmpty()) {
            return new Merge(current, conflicts);
        }

        Json5Document merged = current;
        for (var edit : edits.entrySet()) {
            JsonElement value = mergedValue(edit.getKey(), edit.getValue(), latest);
            if (!Objects.equals(read(latest, edit.getKey()), value)) {
                merged = merged.withValue(edit.getKey(), value);
            }
        }

        return new Merge(merged, List.of());
    }

    /**
     * Call only after a successful save, or an explicit discard using the latest saved document.
     */
    public void acceptSaved(Json5Document saved) {

        baseline = saved.values();
        edits.clear();
        biomeSets.clear();
        resolutions.clear();
    }

    public void resolve(List<String> path, Json5Document current, boolean keepDraft) throws IOException {

        List<String> key = List.copyOf(path);
        if (keepDraft) {
            JsonObject values = current.values();
            for (int length = 1; length < key.size(); length++) {
                List<String> parent = key.subList(0, length);
                JsonElement value = read(values, parent);
                if (value != null && !value.isJsonObject()) {
                    throw new IOException("The section " + String.join(".", parent)
                        + " is no longer an object. Repair that section in the file or choose Use file value."
                        + " Your draft has been retained.");
                }
            }
        }

        if (!keepDraft) {
            edits.remove(key);
        }

        resolutions.put(key, current.values());
    }

    private boolean changedParent(JsonObject expected, JsonObject latest, List<String> path) {

        for (int length = 1; length < path.size(); length++) {
            List<String> parent = path.subList(0, length);
            JsonElement current = read(latest, parent);
            JsonElement original = read(expected, parent);
            if (current != null && !current.isJsonObject()) {
                return true;
            }

            if (current == null && original != null) {
                return true;
            }
        }

        return false;
    }

    private static boolean overlaps(List<String> first, List<String> second) {

        int length = Math.min(first.size(), second.size());
        return first.subList(0, length).equals(second.subList(0, length));
    }

    private static JsonElement read(JsonObject root, List<String> path) {

        JsonElement value = root;
        for (String key : path) {
            if (value == null || !value.isJsonObject()) {
                return null;
            }

            value = value.getAsJsonObject().get(key);
        }

        return value;
    }

    public record Merge(Json5Document document, List<List<String>> conflicts) {

        public Merge {

            conflicts = List.copyOf(conflicts);
        }

        public boolean canSave() {

            return conflicts.isEmpty();
        }
    }
}
