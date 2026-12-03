package com.whichonespink.rtg.definition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;

/**
 * Applies individual definition edits to a mutable candidate document map.
 *
 * <p>Paths select object members or array entries by stable ID, never by array position. Object patches merge
 * fields recursively, while lists require explicit entry edits or replacement. Selected entry IDs can't change
 * as a side effect of an edit.
 *
 * <p>An operation can mutate the candidate before failing. DefinitionResolver owns the copy and discards it
 * when any edit or validator rejects the transaction, so this helper doesn't provide rollback itself.
 */
final class DefinitionPatches {

    private DefinitionPatches() {

    }

    static void apply(Map<DefinitionKey, JsonObject> documents, DefinitionEdit edit) {

        var value = edit.value();
        if (edit.path().isEmpty()) {
            if (edit.before() != null) {
                throw new IllegalArgumentException("Root edits cannot specify before");
            }

            var original = documents.get(edit.definition());
            requireTarget(edit.action(), original != null);
            if (edit.action() == DefinitionEdit.Action.REMOVE) {
                documents.remove(edit.definition());
                return;
            }

            if (!value.isJsonObject()) {
                throw new IllegalArgumentException("Definition root must be an object");
            }

            if (edit.action() == DefinitionEdit.Action.PATCH) {
                merge(original, value.getAsJsonObject(), 0);
            }
            else {
                documents.put(edit.definition(), value.getAsJsonObject());
            }

            return;
        }

        JsonElement parent = documents.get(edit.definition());
        if (parent == null) {
            throw new IllegalArgumentException("Unknown definition " + edit.definition());
        }

        List<String> path = pointer(edit.path());
        var selectedEntries = new ArrayList<JsonElement>();
        var selectedIds = new ArrayList<String>();
        for (int index = 0; index < path.size() - 1; index++) {
            boolean array = parent.isJsonArray();
            parent = child(parent, path.get(index));
            if (array) {
                selectedEntries.add(parent);
                selectedIds.add(entryId(parent));
            }
        }

        String member = path.getLast();
        if (parent.isJsonObject()) {
            if (edit.before() != null) {
                throw new IllegalArgumentException("before applies only to array entries");
            }

            var object = parent.getAsJsonObject();
            requireTarget(edit.action(), object.has(member));
            if (edit.action() == DefinitionEdit.Action.REMOVE) {
                object.remove(member);
            }
            else if (edit.action() == DefinitionEdit.Action.PATCH) {
                merge(object.get(member), value, 0);
            }
            else {
                object.add(member, value);
            }
        }
        else if (parent.isJsonArray()) {
            editArray(parent.getAsJsonArray(), member, edit, value);
        }
        else {
            throw new IllegalArgumentException("Path parent must be an object or stable-id array");
        }

        for (int index = 0; index < selectedEntries.size(); index++) {
            if (!selectedIds.get(index).equals(entryId(selectedEntries.get(index)))) {
                throw new IllegalArgumentException("An edit cannot change a selected entry's id");
            }
        }
    }

    private static void editArray(JsonArray array, String member, DefinitionEdit edit, JsonElement value) {

        String id = selector(member);
        int index = find(array, id);
        requireTarget(edit.action(), index >= 0);
        if (edit.action() == DefinitionEdit.Action.REMOVE) {
            array.remove(index);
            return;
        }

        if (edit.action() == DefinitionEdit.Action.PATCH) {
            merge(array.get(index), value, 0);
            if (!id.equals(entryId(array.get(index)))) {
                throw new IllegalArgumentException("An entry patch cannot change its id");
            }

            return;
        }

        if (!id.equals(entryId(value))) {
            throw new IllegalArgumentException("Entry id must match its selector");
        }

        if (edit.action() == DefinitionEdit.Action.REPLACE) {
            array.set(index, value);
            return;
        }

        int insertion = array.size();
        if (edit.before() != null) {
            insertion = find(array, edit.before());
            if (insertion < 0) {
                throw new IllegalArgumentException("Unknown before entry " + edit.before());
            }
        }

        var tail = new ArrayList<JsonElement>();
        while (array.size() > insertion) {
            tail.add(array.remove(insertion));
        }

        array.add(value);
        for (var entry : tail) {
            array.add(entry);
        }
    }

    private static void requireTarget(DefinitionEdit.Action action, boolean exists) {

        if (action == DefinitionEdit.Action.ADD ? exists : !exists) {
            throw new IllegalArgumentException("Target " + (exists ? "already exists" : "does not exist"));
        }
    }

    private static JsonElement child(JsonElement parent, String member) {

        if (parent.isJsonObject() && parent.getAsJsonObject().has(member)) {
            return parent.getAsJsonObject().get(member);
        }

        if (parent.isJsonArray()) {
            int index = find(parent.getAsJsonArray(), selector(member));
            if (index >= 0) {
                return parent.getAsJsonArray().get(index);
            }
        }

        throw new IllegalArgumentException("Missing path member " + member);
    }

    private static String selector(String member) {

        if (!member.startsWith("@") || member.length() < 2) {
            throw new IllegalArgumentException("Array paths require @stable-id, not numeric positions");
        }

        return member.substring(1);
    }

    private static int find(JsonArray array, String id) {

        int found = -1;
        var ids = new HashSet<String>();
        for (int index = 0; index < array.size(); index++) {
            String candidate = entryId(array.get(index));
            if (!ids.add(candidate)) {
                throw new IllegalArgumentException("Duplicate array id " + candidate);
            }

            if (id.equals(candidate)) {
                found = index;
            }
        }

        return found;
    }

    private static String entryId(JsonElement value) {

        if (value != null && value.isJsonObject()) {
            var id = value.getAsJsonObject().get("id");
            if (id != null && id.isJsonPrimitive() && id.getAsJsonPrimitive().isString()
                && !id.getAsString().isBlank()) {
                return id.getAsString();
            }
        }

        throw new IllegalArgumentException("Array entry requires a nonempty string id");
    }

    private static void merge(JsonElement target, JsonElement patch, int depth) {

        if (depth > 64 || !target.isJsonObject() || !patch.isJsonObject()) {
            throw new IllegalArgumentException("Patch requires objects with depth at most 64; use replace for lists");
        }

        var object = target.getAsJsonObject();
        for (var entry : patch.getAsJsonObject().entrySet()) {
            var value = entry.getValue();
            var previous = object.get(entry.getKey());
            if (value.isJsonNull() || value.isJsonArray() || (previous != null && previous.isJsonArray())) {
                throw new IllegalArgumentException("Patch cannot contain null or arrays; use remove or replace");
            }

            if (value.isJsonObject()) {
                var existing = object.get(entry.getKey());
                if (existing == null) {
                    existing = new JsonObject();
                    object.add(entry.getKey(), existing);
                }

                merge(existing, value, depth + 1);
            }
            else {
                object.add(entry.getKey(), value.deepCopy());
            }
        }
    }

    private static List<String> pointer(String source) {

        var result = new ArrayList<String>();
        for (String part : source.substring(1).split("/", -1)) {
            var decoded = new StringBuilder();
            for (int index = 0; index < part.length(); index++) {
                char character = part.charAt(index);
                if (character == '~') {
                    if (++index >= part.length() || (part.charAt(index) != '0' && part.charAt(index) != '1')) {
                        throw new IllegalArgumentException("Invalid JSON Pointer escape");
                    }

                    character = part.charAt(index) == '0' ? '~' : '/';
                }

                decoded.append(character);
            }

            result.add(decoded.toString());
        }

        if (result.size() > 64) {
            throw new IllegalArgumentException("Definition path is too deep");
        }

        return result;
    }
}
