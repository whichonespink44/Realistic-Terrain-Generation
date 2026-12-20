package com.whichonespink.rtg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import example.rtg.ForestPlacement;
import example.rtg.RockPileDecorations;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.api.decoration.CustomDecoration;
import com.whichonespink.rtg.api.decoration.DecorationContext;
import com.whichonespink.rtg.api.decoration.DecorationContributor;
import com.whichonespink.rtg.api.decoration.DecorationRegistrar;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.DecorationEngine;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.custom.CustomDecorationContext;
import com.whichonespink.rtg.decoration.custom.CustomDecorationExecutor;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.DefinitionLayer;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions;

/**
 * Registers a fixture decoration and checks the custom decoration API through runtime placement.
 *
 * <p>Covers registration lifetime, codec validation, prepared instances, bounded context access and rejected
 * writes. Also loads the published examples and checks that custom brushes reach normal recipe scheduling.
 */
public final class CustomDecorationTest implements DecorationContributor {

    private static DecorationRegistrar expired;

    @Override
    public void register(DecorationRegistrar registrar) {

        RockPileDecorations.register(registrar, "rtg-test");
        registrar.register(Identifier.parse("rtg-test:reject"), Codec.INT.fieldOf("mode").codec(), Reject::new);
        CustomDecorationExecutionTest.register(registrar);
        expired = registrar;
        try {
            RockPileDecorations.register(registrar, "rtg-test");
            throw new AssertionError("Duplicate registration accepted");
        }
        catch (IllegalArgumentException expected) {

            // The original type must remain intact.
        }

        try {
            RockPileDecorations.register(registrar, "foreign");
            throw new AssertionError("Foreign namespace accepted");
        }
        catch (IllegalArgumentException expected) {

            // Providers cannot replace another mod's type.
        }
    }

    private record Reject(int mode) implements CustomDecoration {

        @Override
        public boolean place(DecorationContext context) {

            context.setBlock(context.origin(), Blocks.GOLD_BLOCK.defaultBlockState());
            if (mode == 1) {
                throw new IllegalStateException("Fixture failure");
            }

            return false;
        }
    }

    public static void run(MinecraftServer server) {

        try {
            RockPileDecorations.register(expired, "rtg-test");
            throw new AssertionError("Expired registration accepted");
        }
        catch (IllegalStateException expected) {

            // No late registration while worlds are running.
        }

        var level = server.overworld();
        var origin = new BlockPos(8, 240, 8);
        level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), 2);
        for (int y = 0; y < 4; y++) {
            level.setBlock(origin.above(y), Blocks.AIR.defaultBlockState(), 2);
        }

        var settings = new JsonObject();
        settings.addProperty("height", 2);
        var brush = new Brush("test:rock_pile", "Rock pile", "rtg-test:rock_pile", true, settings);
        require(brush.custom() == brush.custom(), "Prepared instance is reused");
        JsonObject editedSettings = brush.settings();
        editedSettings.addProperty("height", 3);
        Brush editedBrush = brush.withSettings(editedSettings);
        require(editedBrush.custom() != brush.custom() && editedBrush.custom() == editedBrush.custom(),
            "Settings replacement refreshes the prepared custom instance once");
        require(brush.settings().get("height").getAsInt() == 2
                && editedBrush.settings().get("height").getAsInt() == 3,
            "Custom settings replacement leaves the original unchanged");
        editedSettings.addProperty("height", 99);
        require(editedBrush.settings().get("height").getAsInt() == 3,
            "Replacement settings are detached from their input");
        try {
            brush.withSettings(editedSettings);
            throw new AssertionError("Invalid custom replacement accepted");
        }
        catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("rtg-test:rock_pile"), "Replacement retains codec validation");
        }

        require(CustomDecorationExecutor.place(level, origin, "minecraft:forest", brush, new Random(42)),
            "Public example executes through runtime dispatcher");
        require(level.getBlockState(origin.above()).is(Blocks.MOSSY_COBBLESTONE), "Codec settings reach placement");
        settings.addProperty("height", 99);
        require(brush.settings().get("height").getAsInt() == 2, "Input settings are detached");
        try {
            new Brush("test:invalid", "Invalid", "rtg-test:rock_pile", true, settings);
            throw new AssertionError("Invalid custom codec accepted");
        }
        catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("rtg-test:rock_pile"), "Codec errors identify the type");
        }

        level.setBlock(origin, Blocks.AIR.defaultBlockState(), 2);
        for (int mode = 0; mode <= 1; mode++) {
            var payload = new JsonObject();
            payload.addProperty("mode", mode);
            var reject = new Brush("test:reject", "Reject", "rtg-test:reject", true, payload);
            try {
                require(!CustomDecorationExecutor.place(level, origin, "minecraft:forest", reject, new Random(1)),
                    "False rejects buffered writes");
                require(mode == 0, "Exception must propagate");
            }
            catch (IllegalStateException expected) {
                require(mode == 1 && expected.getMessage().contains("test:reject"), "Failure attribution");
            }

            require(level.getBlockState(origin).isAir(), "Rejected or throwing callback leaves no partial writes");
        }

        var context = new CustomDecorationContext(level, origin, "minecraft:forest", new Random(3));
        require(!context.contains(origin.offset(16, 0, 0)), "No neighbouring chunk access");
        require(!context.contains(origin.above(33)), "Vertical access bounded");
        try {
            context.block(origin.offset(16, 0, 0));
            throw new AssertionError("Out of bounds read accepted");
        }
        catch (IllegalArgumentException expected) {

            // Bounds are enforced, not just advisory.
        }

        try {
            context.setBlock(origin, Blocks.CHEST.defaultBlockState());
            throw new AssertionError("Block entity write accepted");
        }
        catch (IllegalArgumentException expected) {

            // No block entity lifecycle is exposed by this alpha callback.
        }

        var crossThread = CompletableFuture.runAsync(new Runnable() {

            @Override
            public void run() {

                try {
                    context.origin();
                    throw new AssertionError("Cross-thread context accepted");
                }
                catch (IllegalStateException expected) {

                    // Call-scoped access must stay on the generation thread.
                }
            }
        });
        crossThread.join();
        try {
            for (int index = 0; index < 4097; index++) {
                context.block(origin);
            }

            throw new AssertionError("Read budget not enforced");
        }
        catch (IllegalStateException expected) {
            require(expected.getMessage().contains("4096"), "Read budget diagnostic");
        }

        context.close();
        try {
            context.origin();
            throw new AssertionError("Expired context accepted");
        }
        catch (IllegalStateException expected) {

            // Retained contexts cannot touch a later world.
        }

        settings.addProperty("height", 2);
        settings.addProperty("typo", true);
        try {
            new Brush("test:typo", "Typo", "rtg-test:rock_pile", true, settings);
            throw new AssertionError("Unknown custom setting accepted");
        }
        catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains("typo"), "Unknown field diagnostic");
        }

        scheduling(server, brush);
        examples(server);
        System.out.println(
            "SMOKE PASS: custom decoration lifecycle, codecs, bounded writes, rollback and public examples");
    }

    private static void scheduling(MinecraftServer server, Brush brush) {

        var level = server.overworld();
        var chunkOrigin = new BlockPos(0, 0, 0);
        String biome = level.getBiome(new BlockPos(8, 240, 8)).unwrapKey().orElseThrow().identifier().toString();
        var configured = brush.distribution(new BrushDistribution(2, 64, 0));
        var recipe = new BiomeRecipe(false, false, Map.of(), List.of(configured));
        var book = new RecipeBook(4, Map.of(biome, recipe));
        var first = new ArrayList<BlockPos>();
        for (int run = 0; run < 2; run++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    level.setBlock(new BlockPos(x, 239, z), Blocks.STONE.defaultBlockState(), 2);
                    for (int y = 240; y <= 244; y++) {
                        level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }

            var frame = new ChunkDecorationContext(book, level, chunkOrigin);
            var previous = ChunkDecorationContext.CURRENT.get();
            ChunkDecorationContext.CURRENT.set(frame);
            try {
                DecorationEngine.decorate(frame);
                DecorationEngine.decorate(frame);
            }
            finally {
                if (previous == null) {
                    ChunkDecorationContext.CURRENT.remove();
                }
                else {
                    ChunkDecorationContext.CURRENT.set(previous);
                }
            }

            var positions = new ArrayList<BlockPos>();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    var pos = new BlockPos(x, 240, z);
                    if (level.getBlockState(pos).is(Blocks.MOSSY_COBBLESTONE)) {
                        positions.add(pos);
                    }
                }
            }

            require(!positions.isEmpty() && positions.size() <= 2, "Custom brush reaches normal scheduling once");
            if (run == 0) {
                first.addAll(positions);
            }
            else {
                require(first.equals(positions), "Custom scheduling repeats deterministically");
            }
        }
    }

    private static void examples(MinecraftServer server) {

        try {
            var source = (RtgBiomeSource) server.overworld().getChunkSource().getGenerator().getBiomeSource();
            var adapter = new AuthoringDefinitions(source.authoring(), server.registryAccess());
            var documents = new TreeMap<>(PlacementDefinitions.baseline().documents());
            documents.putAll(adapter.documents());
            documents.putAll(MarkerDefinitions.documents());
            documents.putAll(NativeFeatureDefinitions.documents());
            var nativeFeatures = new NativeFeatureDefinitions(server.registryAccess(),
                server.overworld().getChunkSource().getGenerator()::getBiomeGenerationSettings);
            var resolver = new DefinitionResolver(documents, List.of(adapter, new MarkerDefinitions(), nativeFeatures));
            resolver.contributors(Map.of("rtg_example:definitions", new ForestPlacement()));
            int priority = 0;
            for (String name : List.of("placement", "surface", "markers", "native-features", "native-attachments",
                "native-configured", "regional-surface", "rock-piles", "rock-piles-higher",
                "rock-piles-remove")) {
                var path = Path.of(System.getProperty("rtg.examples"), "packs", name,
                    "data/rtg_example/rtg/definitions/example.json");

                // The test host owns rtg-test; the separately packaged example owns rtg_example.
                String json = Files.readString(path);
                if (!FabricLoader.getInstance().isModLoaded("rtg_example")) {
                    json = json.replace("\"type\": \"rtg_example:rock_pile\"", "\"type\": \"rtg-test:rock_pile\"");
                }

                var layer = DefinitionLayer.decode(JsonParser.parseString(json).getAsJsonObject(), name);
                require(layer.warnings().isEmpty(), "Example layer syntax: " + name);
                var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, priority++, "test:" + name);
                for (var transaction : layer.transactions()) {
                    require(resolver.apply(origin, transaction.id(), transaction.edits()), "Example applies: " + name);
                }
            }

            var resolved = resolver.freeze();
            require(resolved.warnings().isEmpty(), "No example warnings: " + resolved.warnings());
            require(nativeFeatures.resolve(resolved.definitions()).size() == 2,
                "Public native reference examples validate both forms");
            var markers = MarkerDefinitions.resolve(resolved.definitions());
            require(markers.azalea().block().is(Blocks.COARSE_DIRT) && markers.azalea().maximumBlocks() == 3,
                "Public marker pack resolves its material and size");
            var placement = PlacementDefinitions.compile(resolved.definitions());
            require(placement.documents().get(new DefinitionKey(
                    "rtg:placement", "rtg:woodland_hosts")).toString().contains("rtg_example:forest_host"),
                "Public placement contributor supplies a valid group");
            var authored = adapter.resolve(resolved.definitions());
            var tuning = authored.tuning();
            var surfaces = authored.surfaces().plan("minecraft:forest");
            var woodland = surfaces.variant("rtg:young_woodland").treatment();
            require(woodland.mixes().getFirst().block().equals("minecraft:coarse_dirt"),
                "Regional pack changes the Young Woodland mix");
            var inherited = surfaces.variant("rtg:elderwood").treatment();
            require(inherited.mixes().equals(tuning.surface().ground().rules("minecraft:forest")),
                "Elderwood still inherits the Forest mixes");

            var forest = tuning.decorations().recipe("minecraft:forest");
            require(forest.brushes().stream().noneMatch(CustomDecorationTest::exampleBrush),
                "Higher-priority removal wins in the base");
            for (var variant : forest.variants()) {
                require(variant.brushes().stream().noneMatch(CustomDecorationTest::exampleBrush),
                    "Higher-priority removal wins");
            }

            var invalidResolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
            var invalid = JsonParser.parseString("""
                {"id":"test:invalid","name":"Invalid","type":"rtg-test:rock_pile","enabled":true,
                 "settings":{"height":99}}
                """);
            require(!invalidResolver.apply(new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:bad"),
                    "test:bad", List.of(new DefinitionEdit(
                        DefinitionEdit.Action.ADD,
                        new DefinitionKey("rtg:decoration", "rtg:settings"),
                        "/biomes/minecraft:forest/brushes/@test:invalid", invalid, null))),
                "Bad custom codec rejects the pack transaction");
            var rejected = invalidResolver.freeze();
            require(rejected.accepted().isEmpty() && rejected.warnings().size() == 1,
                "Rejected custom transaction retains the earlier graph");
            require(server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE)
                .getValue(Identifier.parse("minecraft:flower_default")) != null, "Native example reference exists");
            require(tuning.decorations().recipe("minecraft:forest").overrides().get("minecraft:flower_default"),
                "Native feature example retains its native placement path");
        }
        catch (Exception exception) {
            throw new AssertionError("Public examples failed", exception);
        }
    }

    private static boolean exampleBrush(Brush brush) {

        return brush.id().equals("rtg_example:rock_pile");
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
