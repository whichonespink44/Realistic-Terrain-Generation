package com.whichonespink.rtg;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.maritime.CoastalDefinition;
import com.whichonespink.rtg.definition.WorldDefinitions;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Checks world-bound placement definitions loaded from real test resources and ordered pack layers.
 *
 * <p>Covers rejected edits, independent world resolutions and the binding shared by generator copies and previews.
 * Also runs the authoring checks once the server's definitions are available.
 */
public final class DefinitionLoadingTest {

    public static void run(MinecraftServer server) {

        var source = (RtgBiomeSource) server.overworld().getChunkSource().getGenerator().getBiomeSource();
        var bound = source.placementDefinitions();
        require(bound.definition("coastal_policy", CoastalDefinition.class).deepHeight == 44,
            "Startup hook consumes real test-mod data resource before generation");
        require(PlacementDefinitions.baseline().definition("coastal_policy", CoastalDefinition.class).deepHeight == 43,
            "World resources do not mutate bundled defaults");
        var generator = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator)
            server.overworld().getChunkSource().getGenerator();
        var preview = new TerrainSampler(server.registryAccess(), source, server.overworld().getSeed(),
            generator.generatorSettings().value());

        // Constructor wrapping must retain the world definition identity in diagnostic samplers.
        var copied = (RtgBiomeSource) RtgBiomeSource.select(source, generator.generatorSettings());
        require(copied.placementDefinitions() == bound, "Generator wrappers inherit immutable world rules");
        require(((RtgBiomeSource) preview.generator().getBiomeSource()).placementDefinitions() == bound,
            "Preview sampler retains world definitions");
        try {
            source.bindPlacement(PlacementDefinitions.baseline(),
                server.registryAccess().lookupOrThrow(Registries.BIOME), 1234);
            throw new AssertionError("Running rules were replaced");
        }
        catch (IllegalStateException expected) {
            require(source.placementDefinitions() == bound, "Running world rejects rebinding");
        }

        try {
            resourceOrdering(server);
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }

        AuthoringLoadingTest.run(server);
        System.out.println("SMOKE PASS: world definitions, resource priority, invalid-layer rollback and isolation");
    }

    private static void resourceOrdering(MinecraftServer server) throws IOException {

        Path root = Files.createTempDirectory(FabricLoader.getInstance().getGameDir(), "definition-check-");
        var low = pack(root, "low", layer("low", 45));
        var high = pack(root, "high", layer("high", 46));
        var invalid = pack(root, "invalid", layer("bad", 100));
        Files.writeString(root.resolve("invalid/data/check/rtg/definitions/z-broken.json"), "{not json");
        var biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
        PlacementDefinitions first;
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(low, high, invalid))) {
            var result = WorldDefinitions.resolve(resources, biomes, Map.of());
            require(result.accepted().size() == 2 && result.warnings().size() == 2,
                "Both same-path pack layers apply; invalid and malformed layers are isolated");
            first = PlacementDefinitions.compile(result.definitions());
            require(first.definition("coastal_policy", CoastalDefinition.class).deepHeight == 46,
                "Highest valid pack wins");
        }

        var secondLow = pack(root, "low", layer("low", 45));
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(secondLow))) {
            var second = PlacementDefinitions.compile(
                WorldDefinitions.resolve(resources, biomes, Map.of()).definitions());
            var signals = new TerrainSignals(-.5, 0, 0, 0, .3, .5, 0);
            var one = new InitialBiomeSelection(first);
            var two = new InitialBiomeSelection(second);
            require(one.choose(signals, 45.5, 320).family().equals("O"), "First world's deep ocean rule");
            require(two.choose(signals, 45.5, 320).family().equals("S"), "Second world's shelf rule");
            require(one.choose(signals, 45.5, 320).family().equals("O"), "Second resolution leaves first unchanged");
        }
    }

    private static PathPackResources pack(Path root, String id, String json) throws IOException {

        Path directory = root.resolve(id);
        Path document = directory.resolve("data/check/rtg/definitions/shared.json");
        Files.createDirectories(document.getParent());
        Files.writeString(document, json);
        return new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.WORLD,
            Optional.empty()), directory);
    }

    private static String layer(String id, double height) {

        return "{\"version\":1,\"transactions\":[{\"id\":\"check:" + id + "\",\"edits\":[{"
            + "\"action\":\"patch\",\"type\":\"rtg:placement\",\"definition\":\"rtg:coastal_policy\","
            + "\"path\":\"\",\"value\":{\"deepHeight\":" + height + "}}]}]}";
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private DefinitionLoadingTest() {

    }
}
