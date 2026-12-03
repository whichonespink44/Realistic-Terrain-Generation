package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.config.file.ConfigFileSnapshot;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Saved choices for the next world startup; saving never mutates the active snapshot.
 */
public final class WorldGenerationFile {

    private final ConfigFileSnapshot snapshot;
    private final Json5Document document;
    private final GenerationPolicies policies;

    private WorldGenerationFile(ConfigFileSnapshot snapshot, Json5Document document) throws IOException {

        this.snapshot = snapshot;
        this.document = document;
        JsonObject values = document.values();
        JsonElement version = values.get("schema_version");
        if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()
            || !version.getAsString().equals("1")) {
            throw new IOException("Unsupported generation settings schema in " + snapshot.path());
        }

        policies = GenerationPolicies.fromJson(values);
    }

    public static WorldGenerationFile load(Path worldRoot, GenerationPolicies defaults) throws IOException {

        Objects.requireNonNull(defaults, "defaults");
        Path path = worldRoot.resolve("rtg/generation.json5");
        ConfigFileSnapshot snapshot = ConfigFileSnapshot.read(path);
        if (!snapshot.exists()) {
            JsonObject values = defaults.toJson();
            values.addProperty("schema_version", 1);
            String text = "// World generation choices. Changes apply after restarting, to new chunks only.\n"
                + new GsonBuilder().setPrettyPrinting().create().toJson(values) + "\n";
            new WorldGenerationFile(snapshot, Json5Document.parse(text));
            snapshot.saveValidated(text);
            snapshot = ConfigFileSnapshot.read(path);
        }

        return new WorldGenerationFile(snapshot, Json5Document.parse(snapshot.text()));
    }

    public String revision() {

        try {
            byte[] bytes = document.text().getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public GenerationPolicies policies() {

        return policies;
    }

    public void save(GenerationPolicies replacement) throws IOException {

        Json5Document updated = document;
        for (var section : replacement.toJson().entrySet()) {
            for (var entry : section.getValue().getAsJsonObject().entrySet()) {
                updated = updated.withValue(List.of(section.getKey(), entry.getKey()), entry.getValue());
            }
        }

        new WorldGenerationFile(snapshot, updated);
        snapshot.saveValidated(updated.text());
    }
}
