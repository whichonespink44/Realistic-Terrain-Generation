package com.whichonespink.rtg.generation.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Provides access to live resolved authoring settings and a saved copy for offline readers.
 * The server path prefers settings bound to RtgBiomeSource and otherwise asks WorldSettingsBaseline.
 *
 * <p>The path-only reader prefers rtg/resolved-authoring.json, falls back to the applied legacy terrain
 * file, then uses defaults. cache() writes the resolved copy for offline use. Startup definition resolution
 * doesn't read that cache as an input, and these methods don't read uncommitted editor drafts.
 */
public final class WorldSettingsSnapshot {

    private static final JsonDocumentFile<GenerationSettings> FILE = new JsonDocumentFile<>(GenerationSettings.class,
        8 * 1024 * 1024);

    public static GenerationSettings applied(Path root) throws IOException {

        Path resolved = root.resolve("rtg/resolved-authoring.json");
        if (Files.exists(resolved)) {
            return FILE.read(resolved);
        }

        Path path = root.resolve("rtg-workbench/terrain.json");
        return Files.exists(path) ? FILE.read(path) : GenerationSettings.completePreset();
    }

    /**
     * Prefer the bound live settings. Fall back to startup defaults only before authoring is bound.
     */
    public static GenerationSettings applied(MinecraftServer server) throws IOException {

        return applied(server, server.overworld().getChunkSource().getGenerator());
    }

    public static GenerationSettings applied(MinecraftServer server, ChunkGenerator generator) throws IOException {

        if (generator.getBiomeSource() instanceof RtgBiomeSource source && source.authoring() != null) {
            return source.authoring();
        }

        return WorldSettingsBaseline.baseline(server, generator);
    }

    /**
     * Offline editor cache only. Startup resolution never reads this file as input.
     */
    public static void cache(MinecraftServer server, GenerationSettings tuning) throws IOException {

        Path path = server.getWorldPath(LevelResource.ROOT)
            .resolve("rtg/resolved-authoring.json");
        Files.createDirectories(path.getParent());
        FILE.write(path, tuning);
    }

    private WorldSettingsSnapshot() {

    }
}
