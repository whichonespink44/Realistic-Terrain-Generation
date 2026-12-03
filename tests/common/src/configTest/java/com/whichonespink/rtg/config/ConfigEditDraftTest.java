package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.config.edit.ConfigEditDraft;
import com.whichonespink.rtg.config.edit.ConfigEditFile;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks how a configuration draft merges edits against a changed document.
 *
 * <p>Assertions cover independent edits, conflicting parents, insertions, defensive copies and
 * dirty-state transitions. File fixtures also check persistence. Preparing a merge mustn't mark
 * the draft saved or discard external comments and unrelated values.</p>
 */
final class ConfigEditDraftTest {

    private ConfigEditDraftTest() {

    }

    static void run(Path directory) throws IOException {

        persistence(directory);

        List<String> path = List.of("creation", "size");
        var original = Json5Document.parse("// mine\n{creation: {size: 1, other: 'keep'}, unknown: 0x10}");
        var draft = new ConfigEditDraft(original);
        draft.set(path, new JsonPrimitive(2));
        var external = Json5Document.parse("// updated comment\n{creation: {size: 1, other: 'edited'}, unknown: 0x10}");
        var merged = draft.prepare(external);
        check(merged.canSave(), "Independent edits merge");
        check(merged.document().text().contains("size: 2"), "Draft value installed");
        check(merged.document().text().contains("other: 'edited'"), "External value preserved");
        check(merged.document().text().contains("// updated comment"), "External comment preserved");
        check(merged.document().text().contains("unknown: 0x10"), "Unknown formatting preserved");
        check(draft.isDirty(), "Preparing is not saving");
        check(draft.prepare(Json5Document.parse("{creation: {size: 3}}")).conflicts().equals(List.of(path)),
            "Same-setting conflict identified");
        check(!draft.prepare(Json5Document.parse("{} ")).canSave(), "Deleted parent is a conflict");
        check(!draft.prepare(Json5Document.parse("{creation: false}")).canSave(), "Replaced parent is a conflict");
        String identical = "{creation: {size: 2.0}}";
        check(draft.prepare(Json5Document.parse(identical)).document().text().equals(identical),
            "Identical external edits retain their formatting");
        draft.set(path, new JsonPrimitive(1));
        check(!draft.isDirty(), "Returning to baseline clears dirty state");
        draft.set(path, new JsonPrimitive(2));
        draft.acceptSaved(merged.document());
        check(!draft.isDirty(), "Successful save establishes a clean baseline");
        draft.set(path, new JsonPrimitive(1));
        check(draft.isDirty(), "Old value is now a new edit");

        var empty = Json5Document.parse("{ /* retain */ }");
        var inserted = empty.withValue(List.of("mod.id", "biome:id", "water"), new JsonPrimitive("INHERIT"));
        check(inserted.text().contains("/* retain */"), "Insertion preserves comments");
        check(inserted.values().getAsJsonObject("mod.id").getAsJsonObject("biome:id")
            .get("water").getAsString().equals("INHERIT"), "Path segments are literal identifiers");
        var addition = original.withValue(List.of("creation", "new"), new JsonPrimitive(true));
        check(addition.text().contains("other: 'keep'"), "Adding a member preserves siblings");
        check(addition.values().getAsJsonObject("creation").get("new").getAsBoolean(), "Missing member added");

        var object = new JsonObject();
        object.addProperty("enabled", true);
        var isolation = new ConfigEditDraft(empty);
        isolation.set(List.of("entry"), object);
        object.addProperty("enabled", false);
        JsonObject returned = isolation.value(List.of("entry")).getAsJsonObject();
        returned.addProperty("enabled", false);
        check(isolation.value(List.of("entry")).getAsJsonObject().get("enabled").getAsBoolean(),
            "Caller mutation cannot change draft state");
        try {
            isolation.set(List.of("entry", "nested"), new JsonPrimitive(1));
            throw new AssertionError("Overlapping edits accepted");
        }
        catch (IllegalArgumentException expected) {
            check(isolation.isDirty(), "Rejected edit retains existing draft");
        }

        var missing = new ConfigEditDraft(Json5Document.parse("{creation:{}}"));
        missing.set(path, new JsonPrimitive(2));
        check(!missing.prepare(Json5Document.parse("{}")).canSave(),
            "Deleted parent conflicts even when leaf was originally absent");
        try {
            Json5Document.parse("{creation:false}").withValue(path, new JsonPrimitive(2));
            throw new AssertionError("Non-object parent overwritten");
        }
        catch (IOException expected) {
            check(expected.getMessage().contains("not an object"), "Explain unsafe parent");
        }
    }

    private static void persistence(Path directory) throws IOException {

        Path file = directory.resolve("ui-draft.json5");
        Files.writeString(file, "// keep\n{first: 1, second: 1}");
        var editor = ConfigEditFile.open(file);
        editor.draft().set(List.of("first"), new JsonPrimitive(2));
        Files.writeString(file, "// external\n{first: 1, second: 3}");
        check(editor.save().successful(), "Independent edits save");
        check(Files.readString(file).equals("// external\n{first: 2, second: 3}"), "Exact merged file");
        check(!editor.draft().isDirty(), "Saved draft is clean");
        check(!editor.save().written(), "No-op save avoids a rewrite");
        editor.draft().set(List.of("first"), new JsonPrimitive(4));
        Files.writeString(file, "{first: 5, second: 3}");
        check(!editor.save().successful(), "Conflict blocks save");
        check(editor.draft().isDirty(), "Conflict preserves draft");
        check(Files.readString(file).equals("{first: 5, second: 3}"), "Conflict leaves file untouched");
        editor.discard();
        check(editor.draft().value(List.of("first")).getAsInt() == 5, "Discard loads latest saved values");
        editor.draft().set(List.of("first"), new JsonPrimitive(6));
        Files.writeString(file, "{broken:");
        try {
            editor.save();
            throw new AssertionError("Malformed external file overwritten");
        }
        catch (IOException expected) {
            check(editor.draft().isDirty(), "Malformed file preserves draft");
            check(Files.readString(file).equals("{broken:"), "Malformed file left untouched");
        }

        Files.delete(file);
        try {
            editor.save();
            throw new AssertionError("Deleted file recreated silently");
        }
        catch (IOException expected) {
            check(editor.draft().isDirty(), "Missing file preserves draft");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
