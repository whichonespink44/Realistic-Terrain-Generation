package com.whichonespink.rtg.tools;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitionBuilder;
import com.whichonespink.rtg.compat.biomesoplenty.BopPlacementIntegration;
import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions;
import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Exports shipped definition documents without loading a world or discovering installed addons.
 * The build supplies an isolated output directory. Array order is retained because it can affect generation.
 */
public final class DefinitionReference {

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private DefinitionReference() {

    }

    public static void main(String[] args) throws Exception {

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path root = Path.of(args[0]);
        Path output = Path.of(args[1]);
        Path resources = root.resolve("common/src/main/resources");
        Path approved = resources.resolve("data/rtg/baseline_v1/approved_settings.json");
        GenerationSettings settings = JSON.fromJson(Files.readString(approved), GenerationSettings.class);
        if (settings == null) {
            throw new IllegalStateException("Missing approved settings");
        }

        var placement = new PlacementDefinitionBuilder(DefinitionReference::noOptionalMods);
        placement.build();
        var documents = new TreeMap<>(placement.documents());
        documents.putAll(AuthoringDefinitions.split(settings));
        documents.putAll(MarkerDefinitions.documents());
        documents.putAll(NativeFeatureDefinitions.documents());
        if (documents.size() != placement.documents().size() + 6) {
            throw new IllegalStateException("Incomplete baseline definition set");
        }

        var files = new TreeMap<String, String>();
        var index = new StringBuilder("# Definition reference\n\n");
        index.append("Generated from RTG ").append(args[2]).append(" for Minecraft ").append(args[3]);
        index.append(". Don't edit these files by hand.\n\n");
        index.append("These are shipped definition values, not an installable data pack or a resolved world export. ");
        index.append("World settings, user configuration, third-party contributors and data pack edits aren't applied. ");
        index.append("Optional-mod entries already present in the approved settings are retained.\n\n");
        index.append("Use the [definition layering guide](../../DEFINITION_LAYERING.md) to write partial overrides. ");
        index.append("The JSON files are document bodies, not transaction resources. ");
        index.append("The manifest records versions and SHA-256 fingerprints of inputs and exported documents.\n\n");
        index.append("## Shipped definitions\n\n| Type | Definition | Document |\n| --- | --- | --- |\n");
        export(documents, "", files, index);

        var bop = new PlacementDefinitionBuilder(DefinitionReference::bopAvailable);
        bop.contribute("rtg:reference_bop", new BopPlacementIntegration());
        bop.build();
        index.append("\n## RTG's BOP placement contribution\n\n");
        index.append("This view applies RTG's BOP contributor to the shipped placement baseline. ");
        index.append("It doesn't load BOP, validate its registries or represent all of BOP or TerraBlender's behaviour.\n\n");
        index.append("| Type | Definition | Document |\n| --- | --- | --- |\n");
        export(bop.documents(), "integrations/biomesoplenty/", files, index);
        index.append("\n## Underlying resources\n\n");
        index.append("- [Bundled data](../../../common/src/main/resources/data/rtg)\n");
        index.append("- [Optional approved-baseline pack](../../../common/src/main/resources/resourcepacks/approved_baseline)\n");
        index.append("\nRun `./gradlew updateDefinitionReference` to refresh this reference. ");
        index.append("Normal builds verify it without changing tracked files.\n");
        files.put("DEFINITION_REFERENCE.md", index.toString());

        var manifest = new JsonObject();
        manifest.addProperty("rtgVersion", args[2]);
        manifest.addProperty("minecraftVersion", args[3]);
        manifest.addProperty("scope", "shipped defaults and explicit RTG BOP placement contribution");
        var inputs = new JsonObject();
        fingerprintTree(root, resources.resolve("data/rtg"), inputs);
        fingerprintTree(root, resources.resolve("resourcepacks/approved_baseline"), inputs);
        fingerprintTree(root, root.resolve("common/src/main/java"), inputs);
        fingerprintTree(root, root.resolve("tools/definition-reference/src/main"), inputs);
        manifest.add("inputs", inputs);
        var hashes = new JsonObject();
        for (var entry : files.entrySet()) {
            hashes.addProperty(entry.getKey(), hash(entry.getValue()));
        }

        manifest.add("files", hashes);
        files.put("manifest.json", JSON.toJson(sorted(manifest)) + "\n");
        for (var entry : files.entrySet()) {
            Path target = output.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, entry.getValue());
        }

        System.out.println("Exported " + documents.size() + " baseline definitions and "
            + bop.documents().size() + " BOP placement documents.");
    }

    private static boolean noOptionalMods(String id) {

        return false;
    }

    private static boolean bopAvailable(String id) {

        return id.equals("biomesoplenty");
    }

    private static void export(Map<DefinitionKey, JsonObject> documents, String prefix,
                               Map<String, String> files, StringBuilder index) {

        for (var entry : new TreeMap<>(documents).entrySet()) {
            DefinitionKey key = entry.getKey();
            if (!key.type().startsWith("rtg:") || !key.id().startsWith("rtg:")) {
                throw new IllegalArgumentException("Unexpected reference namespace " + key);
            }

            String path = prefix + key.type().substring(4) + "/" + key.id().substring(4) + ".json";
            String json = JSON.toJson(sorted(entry.getValue())) + "\n";
            if (files.putIfAbsent(path, json) != null) {
                throw new IllegalStateException("Duplicate reference path " + path);
            }

            index.append("| `").append(key.type()).append("` | `").append(key.id());
            index.append("` | [JSON](").append(path).append(") |\n");
        }
    }

    private static JsonElement sorted(JsonElement value) {

        if (value.isJsonObject()) {
            var result = new JsonObject();
            for (var entry : new TreeMap<>(value.getAsJsonObject().asMap()).entrySet()) {
                result.add(entry.getKey(), sorted(entry.getValue()));
            }

            return result;
        }

        if (value.isJsonArray()) {
            var result = new JsonArray();
            for (var entry : value.getAsJsonArray()) {
                result.add(sorted(entry));
            }

            return result;
        }

        return value.deepCopy();
    }

    private static void fingerprintTree(Path root, Path directory, JsonObject hashes) throws Exception {

        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted().toList()) {
                if (Files.isRegularFile(path)) {
                    String name = root.relativize(path).toString().replace('\\', '/');
                    hashes.addProperty(name, hash(Files.readString(path).replace("\r\n", "\n")));
                }
            }
        }
    }

    private static String hash(String text) throws Exception {

        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
