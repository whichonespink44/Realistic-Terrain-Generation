package com.whichonespink.rtg.generation.settings;

import com.whichonespink.rtg.generation.GenerationIdentity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Loads the authoring baseline used before world definitions are resolved.
 * An existing rtg-workbench/terrain.json takes precedence over approved resource settings.
 *
 * <p>Without that file, the world's creation snapshot overrides resource layout defaults. If no creation
 * snapshot exists, choices from the biome source or current config are applied and saved to rtg/creation.json.
 * This freezes creation choices for later loads. Bundled worlds also receive a generation identity marker.
 *
 * <p>The compilation check compares the selected layout with the underlying authoring file or resource
 * layout. It doesn't use the resolved-authoring cache as a startup input.
 */
public final class WorldSettingsBaseline {

    private static final JsonDocumentFile<GenerationSettings> FILE = new JsonDocumentFile<>(GenerationSettings.class,
        8 * 1024 * 1024);

    /**
     * Reads legacy authoring before explicit layers. Only creation values are frozen for new worlds.
     */
    public static GenerationSettings baseline(MinecraftServer server,
                                              ChunkGenerator generator) throws IOException {

        return baseline(server.getWorldPath(LevelResource.ROOT), server.getResourceManager(), generator);
    }

    public static GenerationSettings baseline(Path root, ResourceManager resources, ChunkGenerator generator) throws IOException {

        Path path = root.resolve("rtg-workbench/terrain.json");
        boolean bundled = GenerationIdentity.bundled(generator);
        GenerationSettings tuning;
        if (Files.exists(path)) {
            tuning = FILE.read(path);
        }
        else {
            var resource = resources.getResource(Rtg.id(
                bundled ? "baseline_v1/approved_settings.json" : "approved_settings.json"));
            tuning = GenerationSettings.completePreset();
            if (resource.isPresent()) {
                try (var reader = resource.get().openAsReader()) {
                    tuning = new Gson().fromJson(reader, GenerationSettings.class);
                }
            }

            if (tuning == null) {
                throw new IOException("Empty approved RTG settings");
            }

            var creationFile = new JsonDocumentFile<WorldLayoutSettings>(WorldLayoutSettings.class, 65536);
            Path creation = root.resolve("rtg/creation.json");
            if (Files.exists(creation)) {
                tuning = tuning.withWorld(creationFile.read(creation));
            }
            else {
                Files.createDirectories(creation.getParent());
                var source = (RtgBiomeSource) generator.getBiomeSource();
                var choices = source.creation();
                if (choices == null) {
                    choices = WorldgenConfig.current().worldCreation();
                }

                tuning = tuning.withWorld(choices.apply(tuning.world()));
                source.creation(choices);
                creationFile.write(creation, tuning.world());
            }
        }

        if (bundled) {
            Path marker = root.resolve("rtg/generation-id");
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "baseline_v1");
        }

        return tuning;
    }

    public static boolean needsCreationCompilation(MinecraftServer server, ChunkGenerator generator,
                                                   WorldLayoutSettings selected) throws IOException {

        return needsCreationCompilation(server.getWorldPath(LevelResource.ROOT), server.getResourceManager(),
            generator, selected);
    }

    public static boolean needsCreationCompilation(Path root, ResourceManager resources, ChunkGenerator generator,
                                            WorldLayoutSettings selected) throws IOException {

        Path legacy = root.resolve("rtg-workbench/terrain.json");
        if (Files.exists(legacy)) {
            return !FILE.read(legacy).world().equals(selected);
        }

        var resource = resources.getResource(Rtg.id(GenerationIdentity.bundled(generator)
            ? "baseline_v1/approved_settings.json" : "approved_settings.json"));
        if (resource.isEmpty()) {
            return !WorldLayoutSettings.defaults().equals(selected);
        }

        try (var reader = resource.get().openAsReader()) {
            return !new Gson().fromJson(reader, GenerationSettings.class).world().equals(selected);
        }
    }

    private WorldSettingsBaseline() {

    }
}
