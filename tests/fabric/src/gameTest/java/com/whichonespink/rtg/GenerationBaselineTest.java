package com.whichonespink.rtg;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Captures fresh-world generation before a loader migration without touching authoring saves.
 *
 * <p>Each invocation uses fixed seeds and chunk requests. Generation timing excludes snapshot encoding.
 * The test owns its worlds and refuses to replace a previous capture. This synchronous workload measures
 * server chunk generation, not flight-route frame performance.</p>
 */
public final class GenerationBaselineTest {

    private static final long[] SEEDS = {1234567L, 4229393607241102979L};
    private static final List<ChunkPos> CENTRES = List.of(new ChunkPos(0, 0), new ChunkPos(-17, 16),
        new ChunkPos(64, -64), new ChunkPos(-674, -810));
    private final long seed;
    private final Path output;
    private final boolean reverse;

    private GenerationBaselineTest(long seed, Path output, boolean reverse) {

        this.seed = seed;
        this.output = output;
        this.reverse = reverse;
    }

    public static void run(ClientGameTestContext context, Path output) {

        try {
            Files.createDirectories(output.toAbsolutePath().getParent());
            Files.createDirectory(output);
            context.runOnClient(GenerationBaselineTest::prepareClient);
            var metadata = new JsonObject();
            metadata.addProperty("schema", 3);
            metadata.addProperty("smokeDefinitionPatches", false);
            metadata.addProperty("java", System.getProperty("java.runtime.version"));
            metadata.addProperty("os", System.getProperty("os.name"));
            metadata.addProperty("processors", Runtime.getRuntime().availableProcessors());
            metadata.addProperty("maximumHeap", Runtime.getRuntime().maxMemory());
            metadata.addProperty("jvmArguments", ManagementFactory.getRuntimeMXBean().getInputArguments().toString());
            metadata.addProperty("reverse", Boolean.getBoolean("rtg.baseline.reverse"));
            var mods = new TreeMap<String, String>();
            for (var mod : FabricLoader.getInstance().getAllMods()) {
                mods.put(mod.getMetadata().getId(), mod.getMetadata().getVersion().getFriendlyString());
            }

            metadata.add("mods", new GsonBuilder().create().toJsonTree(mods));
            write(output.resolve("environment.json"), metadata);
            for (long seed : SEEDS) {
                var fixture = new GenerationBaselineTest(seed, output, Boolean.getBoolean("rtg.baseline.reverse"));
                try (var world = context.worldBuilder().adjustSettings(fixture::configure).create()) {
                    world.getServer().runOnServer(fixture::capture);
                }
            }

            System.out.println("GENERATION BASELINE COMPLETE: " + output);
        }
        catch (Exception exception) {
            throw new AssertionError("Generation baseline capture failed", exception);
        }
    }

    private static void prepareClient(Minecraft client) {

        if (FabricLoader.getInstance().isModLoaded("rtg_workbench")) {
            throw new AssertionError("Generation baseline requires runtime-only mode");
        }

        client.options.renderDistance().set(2);
        client.options.simulationDistance().set(5);
        client.options.framerateLimit().set(60);
    }

    private void configure(WorldCreationUiState settings) {

        settings.setSeed(Long.toString(seed));
        for (var preset : settings.getNormalPresetList()) {
            if (preset.preset().is(WorldPresets.NORMAL)) {
                settings.setWorldType(preset);
                return;
            }
        }

        throw new AssertionError("Default world type missing");
    }

    private void capture(MinecraftServer server) {

        try {
            var level = server.overworld();
            if (level.getSeed() != seed) {
                throw new AssertionError("World seed differs from requested seed");
            }

            Path directory = Files.createDirectory(output.resolve(Long.toString(seed)));
            var requests = new ArrayList<ChunkPos>();
            for (var centre : CENTRES) {
                for (int z = -1; z <= 1; z++) {
                    for (int x = -1; x <= 1; x++) {
                        requests.add(new ChunkPos(centre.x() + x, centre.z() + z));
                    }
                }
            }

            if (reverse) {
                Collections.reverse(requests);
            }

            // Warm the generation path away from measured chunks.
            for (int x = 200; x < 204; x++) {
                level.getChunk(x, 200);
            }

            var timings = new JsonArray();
            try (var recording = new Recording(Configuration.getConfiguration("profile"))) {
                recording.start();
                for (var pos : requests) {
                    long start = System.nanoTime();
                    level.getChunk(pos.x(), pos.z());
                    long elapsed = System.nanoTime() - start;
                    var timing = new JsonObject();
                    timing.addProperty("x", pos.x());
                    timing.addProperty("z", pos.z());
                    timing.addProperty("nanos", elapsed);
                    timings.add(timing);
                }

                recording.stop();
                recording.dump(directory.resolve("generation.jfr"));
            }

            var chunks = new JsonArray();
            var captures = new ArrayList<>(requests);
            if (reverse) {
                Collections.reverse(captures);
            }

            for (var pos : captures) {
                chunks.add(GenerationCapture.write(level, level.getChunk(pos.x(), pos.z()), directory));
            }

            var result = new JsonObject();
            result.addProperty("seed", seed);
            result.add("requests", timings);
            result.add("chunks", chunks);
            write(directory.resolve("capture.json"), result);
            System.out.println("GENERATION CAPTURE: seed=" + seed + " chunks=" + chunks.size());
        }
        catch (Exception exception) {
            throw new AssertionError("Cannot capture seed " + seed, exception);
        }
    }

    private static void write(Path path, JsonObject value) throws IOException {

        Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(value) + "\n",
            StandardOpenOption.CREATE_NEW);
    }
}
