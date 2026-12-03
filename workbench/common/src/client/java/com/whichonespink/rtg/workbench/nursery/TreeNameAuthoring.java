package com.whichonespink.rtg.workbench.nursery;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;

/**
 * Writes shared display names only in a recognised source checkout.
 */
public final class TreeNameAuthoring {

    public static void save(Path game, TreeType tree, TreeNames.Names names) throws IOException {

        if (System.getProperty("rtg.test.fixture") != null) {
            throw new IOException("Source name editing is disabled in automated fixtures");
        }

        Path root = game.toAbsolutePath().normalize();
        while (root != null) {
            Path target = root.resolve("common/src/main/resources/assets/rtg/tree_names.json");
            if (Files.exists(root.resolve(".git")) && Files.isRegularFile(target)
                && Files.isDirectory(root.resolve("workbench"))) {
                write(target, tree, names);
                TreeNames.update(tree, names);
                return;
            }

            root = root.getParent();
        }

        throw new IOException("Name editing requires an RTG source authoring profile");
    }

    public static void write(Path target, TreeType tree, TreeNames.Names names) throws IOException {

        JsonObject document;
        try (var reader = Files.newBufferedReader(target, StandardCharsets.UTF_8)) {
            document = JsonParser.parseReader(reader).getAsJsonObject();
        }

        JsonObject value = new JsonObject();
        value.addProperty("primary", names.primary());
        value.addProperty("friendly", names.friendly());
        document.add(tree.name(), value);
        Path temporary = Files.createTempFile(target.getParent(), "tree-names-", ".json");
        try {
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(document) + "\n",
                StandardCharsets.UTF_8);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }

    private TreeNameAuthoring() {

    }
}
