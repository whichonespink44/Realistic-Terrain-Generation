package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.biome.colour.ColourPalette;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks colour draft edits, inheritance removal and shared-save recovery.
 *
 * <p>JSON5 fixtures exercise scoped colour rules, dotted identifiers, validation and concurrent
 * edits. Failure cases check rollback across configuration files, including restoring the absence
 * of a newly created file. These checks don't render colours in the client.</p>
 */
final class ColourEditingTest {

    private ColourEditingTest() {

    }

    static void run(Path directory) throws IOException {

        Path file = directory.resolve("biome-colours.json5");
        String initial = """
            {
              // Personal colours
              global: {water: '#112233'},
              namespaces: {'example.mod': {water: '#223344'}},
              biomes: {'example.mod:forest': {
                water: 'INHERIT',
                grass_variation: {strength: /* retain this explanation */ 0.5, scale: 64, unknown: 7}
              }},
              unknown: {keep: true}
            }

            """;
        Files.writeString(file, initial);
        var session = new ConfigEditingSession(directory, true);
        var scope = List.of("biomes", "example.mod:forest");
        session.setColour(scope, "water", "GLOBAL");
        var palette = palette(session);
        check(palette.resolve("example.mod:forest", BiomeColourSettings.Field.WATER, 0).rgb() == 0x112233,
            "Global mode bypasses namespace defaults");
        session.setColour(scope, "water", "NATIVE");
        check(palette(session).resolve("example.mod:forest", BiomeColourSettings.Field.WATER, 0).rgb() == null,
            "Native mode bypasses local global preference");
        session.setColour(scope, "water", "INHERIT");
        check(palette(session).resolve("example.mod:forest", BiomeColourSettings.Field.WATER, 0).rgb() == 0x223344,
            "Inherit follows namespace");
        session.setGrass(scope, "strength", null);
        check(!session.colours().getAsJsonObject("biomes").getAsJsonObject("example.mod:forest")
            .getAsJsonObject("grass_variation").has("strength"), "Draft removal means omission");
        check(session.save().successful(), "Save omission");
        String saved = Files.readString(file);
        check(saved.contains("retain this explanation") && saved.contains("unknown: 7")
            && saved.contains("Personal colours"), "Reset preserves comments and unknown fields");
        check(!Json5Document.parse(saved).values().getAsJsonObject("biomes")
                .getAsJsonObject("example.mod:forest").getAsJsonObject("grass_variation").has("strength"),
            "Removed field absent on disk");

        session.setColour(scope, "water", "#334455");
        Files.writeString(file, Json5Document.parse(saved)
            .withValue(List.of("biomes", "example.mod:forest", "water"), new JsonPrimitive("#445566")).text());
        var conflict = session.save();
        check(conflict.conflicts().size() == 1, "Same-field edit conflicts");
        String id = conflict.conflicts().getFirst();
        check(session.conflictValue(id).contains("445566"), "Conflict retains dotted biome identifier");
        session.resolve(id, true);
        check(session.save().successful(), "Explicit draft conflict choice saves");
        session.setGrass(scope, "scale", new JsonPrimitive("invalid"));
        check(!session.colourWarnings().isEmpty() && !session.save().successful(), "Invalid grass blocks save");
        session.discard();
        check(session.colourWarnings().isEmpty() && !session.isDirty(), "Discard reloads saved colours");

        for (String source : List.of("{a: 1, b: 2}", "{b: 2, a: 1}", "{a: 1,}", "{a: 1}")) {
            var document = Json5Document.parse(source).withValue(List.of("a"), null);
            check(!document.values().has("a"), "Deletion preserves valid comma layout");
        }

        String beforeColour = Files.readString(file);
        Path world = directory.resolve("worldgen.json5");
        Path client = directory.resolve("client.json5");
        String beforeWorld = Files.readString(world);
        String beforeClient = Files.readString(client);
        var failure = new FailColour();
        var transaction = new ConfigEditingSession(directory, true, failure::write);
        transaction.setColour(scope, "water", "#556677");
        transaction.setNumber(ConfigSettings.ALL.getFirst(), "1.7");
        ConfigSetting flag = ConfigSettings.ALL.getLast();
        transaction.setBoolean(flag, !transaction.value(flag).getAsBoolean());
        check(!transaction.save().successful(), "Colour write failure reported");
        check(Files.readString(world).equals(beforeWorld) && Files.readString(client).equals(beforeClient)
            && Files.readString(file).equals(beforeColour), "Colour failure restores other files");
        check(transaction.isDirty(), "Failed colour save keeps shared draft");

        Files.delete(file);
        var afterWriteFailure = new FailAfterColour();
        var created = new ConfigEditingSession(directory, true, afterWriteFailure::write);
        created.setColour(List.of("global"), "water", "#123456");
        check(!created.save().successful(), "Post-replacement creation failure reported");
        check(!Files.exists(file) && created.isDirty(), "Creation rollback restores absence, not an empty JSON5 file");
    }

    private static ColourPalette palette(ConfigEditingSession session) {

        var warnings = new ArrayList<String>();
        var local = ColourSettings.decode(session.colours(), "test", warnings);
        check(warnings.isEmpty(), "Valid colour draft");
        return new ColourPalette(BiomeColourSettings.defaults(), ColourOverrides.empty(), local);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FailAfterColour {

        private boolean write(ConfigFileSnapshot snapshot, String text) throws IOException {

            snapshot.saveValidated(text);
            throw new IOException("Injected post-replacement failure");
        }
    }

    private static final class FailColour {

        private boolean write(ConfigFileSnapshot snapshot, String text) throws IOException {

            if (snapshot.path().getFileName().toString().equals("biome-colours.json5")) {
                throw new IOException("Injected colour write failure");
            }

            return snapshot.saveValidated(text);
        }
    }
}
