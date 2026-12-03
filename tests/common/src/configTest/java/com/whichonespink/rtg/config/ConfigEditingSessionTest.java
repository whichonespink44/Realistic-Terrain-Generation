package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks shared configuration editing and save-review state across files.
 *
 * <p>The suite compares setting metadata with loader defaults, exercises validation and conflicts,
 * and verifies that invalid input prevents every write. Review snapshots and remote editing
 * restrictions are tested independently of screen widgets.</p>
 */
final class ConfigEditingSessionTest {

    private ConfigEditingSessionTest() {

    }

    static void run(Path directory) throws IOException {

        reviewSnapshots(directory.resolve("review-snapshots"));
        presetEditing(directory.resolve("preset-editing"));

        Path world = directory.resolve("worldgen.json5");
        Path client = directory.resolve("client.json5");
        WorldgenSettings.load(world);
        ClientSettings.load(client);
        var defaults = Json5Document.parse(Files.readString(world)).values();
        var clientDefaults = Json5Document.parse(Files.readString(client)).values();
        var ids = new HashSet<String>();
        for (ConfigSetting setting : ConfigSettings.ALL) {
            check(ids.add(setting.id()), "Unique setting ID");
            JsonObject object = defaults;
            if (setting.file().equals("client")) {
                object = clientDefaults;
            }

            var path = setting.path();
            for (int index = 0; index < path.size() - 1; index++) {
                object = object.getAsJsonObject(path.get(index));
            }

            check(setting.defaultValue().equals(object.get(path.getLast())),
                "Default agrees with loader: " + setting.id());
        }

        check(ConfigSettings.ALL.size() == defaults.getAsJsonObject("world_creation").size()
            + defaults.getAsJsonObject("features").size() + defaults.getAsJsonObject("structures").size()
            + clientDefaults.size(), "All ordinary settings covered");
        ConfigSetting size = ConfigSettings.ALL.getFirst();
        ConfigSetting screenshot = ConfigSettings.ALL.getLast();
        ConfigSetting suppression = null;
        for (var setting : ConfigSettings.ALL) {
            if (setting.key().equals("structures.suppress_exposed_trail_ruins")) {
                suppression = setting;
                break;
            }
        }

        check(suppression != null, "Suppression setting exists");
        var session = new ConfigEditingSession(directory, true);
        session.setNumber(size, "1.5");
        session.setBoolean(screenshot, true);
        session.setBoolean(suppression, true);
        check(!session.value(suppression).getAsBoolean(), "Positive suppression UI inverts stored boolean");
        session.setNumber(size, "-");
        check(session.isDirty() && session.firstInvalid().equals(size), "Incomplete number remains invalid and dirty");
        String before = Files.readString(client);
        check(!session.save().successful(), "Invalid draft cannot save any file");
        check(Files.readString(client).equals(before), "Validation is checked before writes");
        session.setNumber(size, "NaN");
        check(!session.valid(size), "Reject non-finite values");
        session.setNumber(size, "1.5");
        var saved = session.save();
        check(saved.successful() && saved.savedFiles().size() == 2, "Shared save writes both changed files");
        check(!session.isDirty(), "Successful shared save clears draft");
        session.setNumber(size, "1.8");
        session.setBoolean(screenshot, false);
        var changed = Json5Document.parse(Files.readString(world)).withValue(size.path(),
            new JsonPrimitive(2));
        Files.writeString(world, changed.text());
        before = Files.readString(client);
        check(!session.save().conflicts().isEmpty(), "Conflict caught in preflight");
        check(Files.readString(client).equals(before), "Conflict blocks other document writes");
        session.resolve(size.id(), false);
        check(session.text(size).equals("2"), "File conflict choice is displayed immediately");
        check(session.save().successful(), "Resolved file choice allows other pending edits to save");
        session.setNumber(size, "1.7");
        Files.writeString(world, Json5Document.parse(Files.readString(world))
            .withValue(size.path(), new JsonPrimitive(1.9)).text());
        check(!session.save().conflicts().isEmpty(), "New external changes still conflict");
        Files.writeString(world, Json5Document.parse(Files.readString(world))
            .withValue(size.path(), new JsonPrimitive(1.95)).text());
        try {
            session.resolve(size.id(), true);
            throw new AssertionError("A changed conflict was accepted without review");
        }
        catch (IOException expected) {
            check(session.isDirty(), "Changed conflict retains draft");
        }

        session.save();
        session.resolve(size.id(), true);
        check(session.save().successful(), "Explicit draft choice can save");
        Files.writeString(world, Json5Document.parse(Files.readString(world))
            .withValue(size.path(), new JsonPrimitive(2)).text());
        session.discard();
        check(!session.isDirty() && session.text(size).equals("2"), "Discard loads current external values");
        Files.delete(world);
        var remote = new ConfigEditingSession(directory, false);
        check(!remote.editable(size) && remote.value(size) == null,
            "Remote session does not read local generation values");
        remote.setBoolean(screenshot, false);
        check(remote.save().successful(), "Remote session can save client settings alone");
        try {
            remote.reset(size);
            throw new AssertionError("Remote session changed generation defaults");
        }
        catch (IllegalStateException expected) {
            check(!Files.exists(world), "Remote session does not create generation file");
        }
    }

    private static void presetEditing(Path directory) throws IOException {

        Files.createDirectories(directory);
        WorldgenSettings.load(directory.resolve("worldgen.json5"));
        ClientSettings.load(directory.resolve("client.json5"));
        Files.writeString(directory.resolve("biome-colours.json5"), "{}");
        var session = new ConfigEditingSession(directory, true);
        var size = ConfigSettings.ALL.getFirst();
        session.setNumber(size, "1.5");
        session.setAllowed("minecraft:forest", false);
        session.generation(GenerationPolicies.directorsCut());
        check(session.generation().equals(GenerationPolicies.directorsCut()), "Preset applies concrete values");
        check(session.value(size).getAsDouble() == 1.5 && session.excluded().contains("minecraft:forest"),
            "Preset preserves layout and exclusions");
        check(session.save().successful(), "Preset draft saves through the normal review workflow");
        check(GenerationPolicies.fromDefaults(WorldgenSettings.load(directory.resolve("worldgen.json5")).settings())
            .equals(GenerationPolicies.directorsCut()), "Saved defaults retain selected preset");
    }

    private static void reviewSnapshots(Path directory) throws IOException {

        Files.createDirectories(directory);
        try {
            WorldgenSettings.load(directory.resolve("worldgen.json5"));
            ClientSettings.load(directory.resolve("client.json5"));
            var session = new ConfigEditingSession(directory, true);
            check(session.changes().isEmpty(), "Clean review has no changes");
            ConfigSetting number = ConfigSettings.ALL.getFirst();
            session.setNumber(number, "1.5");
            session.setAllowed("minecraft:forest", false);
            session.setColour(List.of("biomes", "minecraft:swamp"), "water", "#112233");
            var snapshot = session.changes();
            check(snapshot.size() == 3, "Review includes settings, biome exclusions and colours");
            for (var change : snapshot) {
                if (change.after() != null && change.after().isJsonArray()) {
                    change.after().getAsJsonArray().add("minecraft:desert");
                }
            }

            check(session.allowed("minecraft:desert"), "Review values cannot mutate the draft");
            session.reset(number);
            check(snapshot.size() == 3 && session.changes().size() == 2, "Review is a detached snapshot");
            check(session.save().successful(), "Reviewed changes use the normal save pipeline");
            check(session.changes().isEmpty(), "Successful save clears the review");
        }
        finally {
            try (var files = Files.walk(directory)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
