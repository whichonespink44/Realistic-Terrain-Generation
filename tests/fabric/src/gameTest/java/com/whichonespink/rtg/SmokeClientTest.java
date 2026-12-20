package com.whichonespink.rtg;

import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.colour.ColourNetworkingTest;
import com.whichonespink.rtg.biome.colour.GrassColourRuntime;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.client.SnowLighting;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;
import com.whichonespink.rtg.config.creation.CreationSelection;
import com.whichonespink.rtg.config.json5.Json5Document;
import com.whichonespink.rtg.config.ui.ColourBiomeCatalogueTest;
import com.whichonespink.rtg.config.ui.ColourSwatchTest;
import com.whichonespink.rtg.config.ui.GenerationUiTest;
import com.whichonespink.rtg.generation.GenerationIdentity;

import io.netty.buffer.Unpooled;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Runs client and integrated-server smoke checks without Workbench installed.
 *
 * <p>The harness owns the test saves and config. Checks world creation and reopening, runtime settings and
 * colour reloads, and calls focused helpers once their client or server state is available.
 */
public final class SmokeClientTest implements FabricClientGameTest {

    private int expectedWater;

    public void runTest(ClientGameTestContext context) {

        String baselineOutput = System.getProperty("rtg.baseline.output");
        if (baselineOutput != null) {
            GenerationBaselineTest.run(context, Path.of(baselineOutput));
            return;
        }

        require(!FabricLoader.getInstance().isModLoaded("rtg_workbench"), "Runtime operates without Workbench");
        System.out.println("SMOKE PASS: runtime without Workbench");
        context.runOnClient(client -> {
            boolean expected = Boolean.parseBoolean(System.getProperty("rtg.smokeSnowFix", "true"));
            try {
                var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/client.json5");
                var config = Json5Document.parse(java.nio.file.Files.readString(path)).values();
                require(config.get("snowLayerSmoothLightingFix").getAsBoolean() == expected,
                    "Fixture config reached actual client directory");
                String lightingPack = "rtg:snow_layer_smooth_lighting_fix";
                require(SnowLighting.enabled == expected,
                    "Snow renderer setting matches config");
                require(!client.getResourcePackRepository().getAvailableIds().contains(lightingPack),
                    "Legacy snow lighting pack is no longer registered");
                require(!client.getResourcePackRepository().getSelectedIds().contains(lightingPack),
                    "Legacy snow lighting pack is not selected");
                for (int h = 2; h <= 14; h += 2) {
                    var resource = client.getResourceManager().getResource(
                        Identifier.withDefaultNamespace("models/block/snow_height" + h + ".json")).orElseThrow();
                    try (var reader = resource.openAsReader()) {
                        var model = JsonParser.parseReader(reader).getAsJsonObject();
                        boolean ao = !model.has("ambientocclusion") || model.get("ambientocclusion").getAsBoolean();
                        require(ao, "Snow models retain smooth light interpolation");
                    }
                }
            }
            catch (Exception exception) {
                throw new AssertionError(exception);
            }

            client.options.renderDistance().set(2);
            client.options.framerateLimit().set(60);
        });
        System.out.println("SMOKE PASS: config loaded and honoured");
        context.runOnClient(SnowLightingTest::run);
        if (Boolean.getBoolean("rtg.snowLightingOnly")) {
            return;
        }

        var creation = new CreationSettings(1.25, .8, .2, 1.3);
        TestWorldSave save;
        var savedRoot = new AtomicReference<Path>();
        var addons = Map.of("rtg_deeper_oceans", "{\"schemaVersion\":1,\"oceanDepth\":40,\"shelfDepth\":20}");
        var firstDefinitions = new AtomicReference<PlacementDefinitions>();
        var marker = new BlockPos(8, 250, 8);
        try (var world = context.worldBuilder().adjustSettings(s -> {
            s.setSeed("1234567");
            s.setWorldType(s.getNormalPresetList().stream().filter(
                p -> p.preset().unwrapKey().orElseThrow().identifier().equals(
                    Rtg.id("rtg"))).findFirst().orElseThrow());
            ((RtgBiomeSource) s.getSettings().selectedDimensions().overworld().getBiomeSource()).creation(creation);
            ((RtgBiomeSource) s.getSettings().selectedDimensions().overworld().getBiomeSource()).addonCreation(addons);
        }).create()) {
            world.getServer().runOnServer(server -> {
                savedRoot.set(server.getWorldPath(LevelResource.ROOT));
                var w = server.overworld();
                var gen = w.getChunkSource().getGenerator();
                require(GenerationIdentity.bundled(gen), "Actual new world uses RTG generation");
                firstDefinitions.set(((RtgBiomeSource) gen.getBiomeSource()).placementDefinitions());
                var source = (RtgBiomeSource) gen.getBiomeSource();
                require(creation.equals(source.creation()), "Selected creation controls reach the world");
                require(addons.equals(source.addonCreation()), "Selected addon controls reach the world");
                require(source.authoring().world().climateBreadth() == 1.25,
                    "Creation controls reach compiled authoring");
                var water = source.authoring().colours().resolve("minecraft:plains", BiomeColourSettings.Field.WATER,
                    BiomeColourSettings.STANDARD_WATER);
                require(water.rgb() != null && water.rgb() != BiomeColourSettings.STANDARD_WATER,
                    "The test world must supply a distinct Plains water colour");
                expectedWater = water.rgb();
                GenerationPolicyTest.run(server);
                ExposurePolicyTest.run(server);
                CustomDecorationTest.run(server);
                NativeFeatureAttachmentTest.run(server);
                var chunk = w.getChunk(0, 0);
                require(chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, 8, 8) > w.getMinY(), "RTG produces solid terrain");
                w.setBlock(marker, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
            });
            context.runOnClient(this::checkPalette);
            ClientHooksTest.run(context);
            GenerationUiTest.run(context);
            context.runOnClient(ColourNetworkingTest::connected);
            world.getServer().runOnServer(ColourNetworkingTest::server);
            ColourSwatchTest.run(context);
            ColourBiomeCatalogueTest.run(context);
            world.getServer().runOnServer(SmokeClientTest::checkServerNativeColours);
            world.getServer().runOnServer(DefinitionLoadingTest::run);
            System.out.println("SMOKE PASS: native palette, local overrides, grass tint and reload");
            save = world.getWorldSave();
        }

        context.runOnClient(client -> checkRecreation(client, savedRoot.get(), creation, addons));
        System.out.println("SMOKE PASS: saved world recreation settings");

        context.runOnClient(ColourNetworkingTest::disconnected);
        System.out.println("SMOKE PASS: colour networking disconnect and delayed update guards");
        System.out.println("SMOKE PASS: RTG world generation");
        try (var reopened = save.open()) {
            context.runOnClient(SmokeClientTest::checkReopenedPalette);
            context.runOnClient(ColourNetworkingTest::reconnected);
            reopened.getServer().runOnServer(server -> {
                var w = server.overworld();
                require(GenerationIdentity.bundled(w.getChunkSource().getGenerator()),
                    "Saved world retains RTG generator");
                var reopenedDefinitions = ((RtgBiomeSource)
                    w.getChunkSource().getGenerator().getBiomeSource()).placementDefinitions();
                var source = (RtgBiomeSource) w.getChunkSource().getGenerator().getBiomeSource();
                require(creation.equals(source.creation()), "Creation controls survive the biome source codec");
                require(addons.equals(source.addonCreation()), "Addon controls survive reopening");
                require(source.authoring().world().climateBreadth() == 1.25,
                    "Saved creation values override shared defaults on reopening");
                require(reopenedDefinitions != firstDefinitions.get(),
                    "Reopening resolves a fresh world-owned ruleset");
                require(reopenedDefinitions.fingerprint().equals(firstDefinitions.get().fingerprint()),
                    "Unchanged packs reopen with identical definitions");
                require(w.getBlockState(marker).is(Blocks.DIAMOND_BLOCK), "Actual saved chunk survived reopening");
                var chunk = w.getChunk(16, 16);
                require(chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, 8, 8) > w.getMinY(),
                    "Reopened world generates additional terrain");
            });
        }

        System.out.println("SMOKE PASS: world save/reopen and continued generation");
        try (var vanilla = context.worldBuilder().adjustSettings(s -> {
            s.setSeed("1234567");
            s.setWorldType(s.getNormalPresetList().stream().filter(
                p -> p.preset().is(WorldPresets.NORMAL)).findFirst().orElseThrow());
        }).create()) {
            vanilla.getServer().runOnServer(server -> {
                var w = server.overworld();
                var gen = w.getChunkSource().getGenerator();
                require(gen instanceof NoiseBasedChunkGenerator noiseGenerator && noiseGenerator.generatorSettings().is(
                    NoiseGeneratorSettings.OVERWORLD), "Default retains native generator settings");
                require(
                    !GenerationIdentity.bundled(gen) && !GenerationIdentity.rtg(gen),
                    "RTG generation is inactive in Default world");
                require(w.getChunk(0, 0).getHeight(Heightmap.Types.OCEAN_FLOOR, 8, 8) > w.getMinY(),
                    "Default generates terrain with RTG installed");
            });
            context.runOnClient(SmokeClientTest::checkVanillaPalette);
        }

        System.out.println("SMOKE PASS: vanilla world compatibility");
        ConfigScreenControlsTest.run(context);
        ColourScreenControlsTest.run(context);
        ColourBiomeCatalogueTest.run(context);
        CreationScreenTest.run(context);
    }

    private static void checkServerNativeColours(MinecraftServer server) {

        var plains = server.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS).value();
        var nativeColours = BiomeColours.nativeColours(plains);
        require((nativeColours.effects().waterColor() & 0xffffff) == 0x3F76E4,
            "Native colours survive shared integrated-server registry mutation");
        var palette = new BiomeColourSettings(Map.of(), Map.of("minecraft:plains", Map.of("water", "NATIVE")));
        var snapshot = new GrassColourRuntime.Snapshot(123, palette, Map.of("minecraft:plains", nativeColours));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
        try {
            GrassColourRuntime.Snapshot.CODEC.encode(buffer, snapshot);
            var decoded = GrassColourRuntime.Snapshot.CODEC.decode(buffer);
            require(decoded.colours().equals(palette), "Palette wire roundtrip");
            require(decoded.nativeColours().get("minecraft:plains").effects().equals(nativeColours.effects()),
                "Guest receives native effects rather than host preferences");
            require(decoded.nativeColours().get("minecraft:plains").attributes().equals(nativeColours.attributes()),
                "Native environment attributes survive the wire codec");
            require(!buffer.isReadable(), "Palette packet consumed exactly");
        }
        finally {
            buffer.release();
        }
    }

    private static void checkReopenedPalette(Minecraft client) {

        var plains = client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS).value();
        require((plains.getWaterColor() & 0xffffff) == 0x123456, "Local preference survives reconnect");
    }

    private static void checkVanillaPalette(Minecraft client) {

        var plains = client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS).value();
        require((plains.getWaterColor() & 0xffffff) == 0x3F76E4,
            "RTG palette and local preferences do not leak into vanilla worlds");
    }

    private static void checkRecreation(Minecraft client, Path root, CreationSettings creation,
                                        Map<String, String> addons) {

        String folder = root.toAbsolutePath().normalize().getFileName().toString();
        try (var access = client.getLevelSource().createAccess(folder)) {
            var file = WorldGenerationFile.load(root,
                GenerationPolicies.gameplayFriendly());
            var pending = GenerationPolicies.directorsCut();
            file.save(pending);
            var data = client.createWorldOpenFlows().recreateWorldData(access);
            var source = (RtgBiomeSource) data.getSecond().selectedDimensions().overworld().getBiomeSource();
            require(creation.equals(source.creation()), "Saved recreation data retains layout choices");
            require(addons.equals(source.addonCreation()), "Saved recreation data retains addon choices");
            var screen = CreateWorldScreen.createFromExisting(client, SmokeClientTest::closeRecreation,
                data.getFirst(), data.getSecond(), null);
            client.setScreenAndShow(screen);
            var selection = (CreationSelection) screen;
            require(pending.equals(selection.rtg$generation()), "Re-create copies offline pending generation settings");
            WorldGenerationFile.load(root, pending).save(file.policies());
            require(creation.equals(selection.rtg$creation()), "Re-create restores RTG layout controls");
            require(addons.equals(selection.rtg$addons()), "Re-create restores addon controls");
            client.setScreenAndShow(null);
        }
        catch (Exception exception) {
            throw new AssertionError("World recreation settings", exception);
        }
    }

    private static void closeRecreation() {

        Minecraft.getInstance().setScreenAndShow(null);
    }

    private void checkPalette(Minecraft client) {

        var plains = client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS).value();
        int inherited = plains.getWaterColor();
        require((inherited & 0xffffff) == expectedWater, "Server authored water reaches client");
        require((BiomeColours.baseEffects(plains).waterColor() & 0xffffff) == 0x3F76E4,
            "Native biome effects remain available");
        writePalette("{global:{water:'#123456',grass_variation:{enabled:true,colour:'#abcdef',"
            + "strength:1,balance:1}}}");
        require((plains.getWaterColor() & 0xffffff) == 0x123456, "Local global beats server biome");
        require((BiomeColourClient.tint(plains, 0, 0, 0xff888888) & 0xffffff) == 0xABCDEF,
            "Local grass variation reaches tint hook");
        writePalette("{global:{water:'NATIVE'}}");
        require((plains.getWaterColor() & 0xffffff) == 0x3F76E4, "Native restores actual native water");
        writePalette("{}");
        require(plains.getWaterColor() == inherited, "Removing override restores inherited colour");
        writePalette("{global:{water:'#123456'}}");
    }

    private static void writePalette(String source) {

        try {
            Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("rtg/biome-colours.json5"), source);
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }

        require(BiomeColourClient.reloadLocalPalette() == 0, "Valid local palette reloads without warnings");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
