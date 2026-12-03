package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonArray;

import com.whichonespink.rtg.config.edit.ConfigEditDraft;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks biome exclusions, fallback selection and section resets in a configuration session.
 *
 * <p>Fixtures include vanilla aliases, unavailable biome IDs and external membership changes.
 * Assertions verify fallback protection, scoped resets and conflict handling without creating
 * biome registries or generating a world.</p>
 */
final class BiomeEditingTest {

    private BiomeEditingTest() {

    }

    static void run(Path directory) throws IOException {

        Path world = directory.resolve("worldgen.json5");
        Path client = directory.resolve("client.json5");
        Files.writeString(world, "{world_creation:{biome_region_size:1.5},biome_exclusions:{excluded:"
            + "['forest','missingmod:unavailable'],fallback_biome:'minecraft:plains'},features:{suppress_sand_disks:false}}");
        Files.writeString(client, "{embedScreenshotDebugData:true}");
        var session = new ConfigEditingSession(directory, true);
        check(!session.allowed("minecraft:forest"), "Short vanilla IDs respected");
        session.setAllowed("minecraft:forest", true);
        session.setAllowed("minecraft:desert", false);
        String external = Files.readString(world).replace("'forest'", "'minecraft:forest','minecraft:swamp'");
        Files.writeString(world, external);
        check(session.save().successful(), "Independent exclusion membership edits merge");
        check(session.allowed("minecraft:forest"), "Removal survives external alias normalisation");
        check(!session.allowed("minecraft:swamp") && !session.allowed("minecraft:desert"),
            "Both independent exclusions preserved");
        check(session.excluded().contains("missingmod:unavailable"), "Unavailable IDs retained");
        try {
            session.setAllowed("minecraft:plains", false);
            throw new AssertionError("Protected fallback excluded");
        }
        catch (IllegalArgumentException expected) {
            check(session.allowed("minecraft:plains"), "Fallback stays allowed");
        }

        session.setFallback("minecraft:desert");
        check(session.allowed("minecraft:desert"), "Selecting fallback removes its exclusion");
        session.setAllowed("minecraft:plains", false);
        check(!session.allowed("minecraft:plains"), "Old fallback can be excluded");
        session.save();
        String beforeReset = Files.readString(world);
        session.resetSection("generation");
        check(session.excluded().isEmpty() && session.fallback().equals("minecraft:plains"),
            "Generation reset restores exclusions and fallback");
        check(session.text(ConfigSettings.ALL.getFirst()).equals("1.5"), "Generation reset leaves world defaults alone");
        check(session.value(ConfigSettings.ALL.getLast()).getAsBoolean(), "Generation reset leaves client alone");
        check(Files.readString(world).equals(beforeReset), "Reset only changes draft");
        session.discard();
        check(session.fallback().equals("minecraft:desert"), "Discard undoes reset");
        session.resetSection("world");
        check(session.text(ConfigSettings.ALL.getFirst()).equals("1.0"), "World section resets defaults");
        check(session.fallback().equals("minecraft:desert"), "World reset leaves generation alone");
        session.resetSection("client");
        check(!session.value(ConfigSettings.ALL.getLast()).getAsBoolean(), "Client reset restores diagnostics default");

        var draft = new ConfigEditDraft(Json5Document.parse("{biome_exclusions:{excluded:[]}}"));
        var exclusions = new JsonArray();
        exclusions.add("minecraft:desert");
        List<String> path = List.of("biome_exclusions", "excluded");
        draft.setBiomeSet(path, exclusions);
        check(!draft.prepare(Json5Document.parse("{biome_exclusions:{excluded:false}}")).canSave(),
            "Malformed external exclusions are a conflict");
        check(!draft.prepare(Json5Document.parse("{}")).canSave(), "Deleted exclusion section is a conflict");
        var remote = new ConfigEditingSession(directory, false);
        try {
            remote.resetSection("generation");
            throw new AssertionError("Remote generation reset accepted");
        }
        catch (IllegalStateException expected) {
            check(!remote.isDirty(), "Remote generation reset leaves client untouched");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
