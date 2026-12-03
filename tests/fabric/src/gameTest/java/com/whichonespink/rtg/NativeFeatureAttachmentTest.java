package com.whichonespink.rtg;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import net.fabricmc.api.ModInitializer;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.nativefeature.CaveFeatureOrder;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAttachments;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions;

/**
 * Registers counted native feature fixtures and checks their world-bound attachment and scheduling.
 *
 * <p>Checks placement modifiers, biome filters, repeatable random values and existing feature seed indexes.
 * Definition validation also covers duplicate and shared references without mutating shared biome settings.
 */
public final class NativeFeatureAttachmentTest implements ModInitializer {

    private static final ThreadLocal<List<Hit>> CAPTURE = new ThreadLocal<>();

    private record Hit(String kind, BlockPos position, int random) {

    }

    @Override
    public void onInitialize() {

        Registry.register(BuiltInRegistries.FEATURE, Identifier.parse("rtg_test:counted_placed"),
            new Counter("placed"));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.parse("rtg_test:counted_configured"),
            new Counter("configured"));
    }

    private static final class Counter extends Feature<NoneFeatureConfiguration> {

        private final String kind;

        private Counter(String kind) {

            super(NoneFeatureConfiguration.CODEC);
            this.kind = kind;
        }

        @Override
        public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {

            var hits = CAPTURE.get();
            if (hits != null) {
                hits.add(new Hit(kind, context.origin().immutable(), context.random().nextInt()));
            }

            return true;
        }
    }

    private static net.minecraft.world.level.biome.BiomeGenerationSettings original(Holder<Biome> biome) {

        return biome.value().getGenerationSettings();
    }

    private static List<net.minecraft.core.HolderSet<net.minecraft.world.level.levelgen.placement.PlacedFeature>>
    features(Holder<Biome> biome) {

        return original(biome).features();
    }

    private record NativeOrder(RtgBiomeSource source) implements Supplier<List<FeatureSorter.StepFeatureData>> {

        @Override
        public List<FeatureSorter.StepFeatureData> get() {

            return FeatureSorter.buildFeaturesPerStep(new ArrayList<>(source.possibleBiomes()),
                NativeFeatureAttachmentTest::features, true);
        }
    }

    public static void run(MinecraftServer server) {

        var level = server.overworld();
        var generator = level.getChunkSource().getGenerator();
        var source = (RtgBiomeSource) generator.getBiomeSource();
        var forest = level.registryAccess().lookupOrThrow(Registries.BIOME)
            .get(Identifier.withDefaultNamespace("forest")).orElseThrow();
        var plains = level.registryAccess().lookupOrThrow(Registries.BIOME)
            .get(Identifier.withDefaultNamespace("plains")).orElseThrow();
        var placed = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE)
            .get(Identifier.parse("rtg_test:counted")).orElseThrow();
        require(generator.getBiomeGenerationSettings(forest).hasFeature(placed.value()), "World-bound attachment");
        require(!original(forest).hasFeature(placed.value()), "Shared biome registry remains unchanged");
        require(generator.getBiomeGenerationSettings(plains) == original(plains), "Unaffected biome keeps identity");
        var originalOrder = CaveFeatureOrder.wrap(source, NativeFeatureAttachmentTest::original,
            new NativeOrder(source)).get();
        var actualOrder = ((NativeFeatureAccess) generator).rtg$featureOrder();
        for (int step = 0; step < originalOrder.size(); step++) {
            for (var feature : originalOrder.get(step).features()) {
                require(originalOrder.get(step).indexMapping().applyAsInt(feature)
                        == actualOrder.get(step).indexMapping().applyAsInt(feature),
                    "Existing native seed index preserved");
            }
        }

        validate(server, originalOrder, forest);
        var cache = StaticCache2D.<GenerationChunkHolder>create(3, 3, 1,
            new FixtureChunks(server)::get);
        var region = new WorldGenRegion(level, cache, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES),
            level.getChunk(3, 3));
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                level.getChunk(x, z).fillBiomesFromNoise(new FixedBiome(forest),
                    level.getChunkSource().randomState().sampler());
            }
        }

        List<Hit> previous = null;
        for (int run = 0; run < 2; run++) {
            var hits = new ArrayList<Hit>();
            CAPTURE.set(hits);
            try {
                generator.applyBiomeDecoration(region, level.getChunk(3, 3), level.structureManager());
            }
            finally {
                CAPTURE.remove();
            }

            int registered = 0;
            int configured = 0;
            for (var hit : hits) {
                require(hit.position().getY() == 240, "Native height modifier applied");
                if (hit.kind().equals("placed")) {
                    registered++;
                }
                else {
                    configured++;
                }
            }

            require(registered == 3 && configured == 3, "Count modifiers run exactly once through native scheduling");
            if (previous != null) {
                require(previous.equals(hits), "Attachment placement and random values are repeatable");
            }

            previous = List.copyOf(hits);
        }

        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                level.getChunk(x, z).fillBiomesFromNoise(new FixedBiome(plains),
                    level.getChunkSource().randomState().sampler());
            }
        }

        var rejected = new ArrayList<Hit>();
        CAPTURE.set(rejected);
        try {
            placed.value().placeWithBiomeCheck(region, generator, RandomSource.create(1), new BlockPos(48, 0, 48));
        }
        finally {
            CAPTURE.remove();
        }

        require(rejected.isEmpty(), "Native biome filter rejects unattached biome");
        System.out.println(
            "SMOKE PASS: native attachment scheduling, modifiers, biome filter, seeds and registry isolation");
    }

    private static void validate(MinecraftServer server, List<FeatureSorter.StepFeatureData> order,
                                 Holder<Biome> forest) {

        var adapter = new NativeFeatureDefinitions(server.registryAccess(), NativeFeatureAttachmentTest::original);
        var resolver = new DefinitionResolver(NativeFeatureDefinitions.documents(), List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:native");
        var entry = JsonParser.parseString("""
            {"id":"test:existing","biome":"minecraft:forest","step":"vegetal_decoration",
             "placedFeature":"minecraft:flower_default"}
            """).getAsJsonObject();
        require(resolver.apply(origin, "test:existing", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD,
                NativeFeatureDefinitions.KEY, "/attachments/@test:existing", entry, null))),
            "Existing native reference accepted");
        for (String invalid : List.of("missing:feature", "minecraft:not_a_feature")) {
            var change = new JsonObject();
            change.addProperty("placedFeature", invalid);
            require(!resolver.apply(origin, "test:invalid_" + invalid.replace(':', '_'), List.of(new DefinitionEdit(
                    DefinitionEdit.Action.PATCH, NativeFeatureDefinitions.KEY, "/attachments/@test:existing", change,
                    null))),
                "Missing feature rejects transaction");
        }

        var wrongStage = new JsonObject();
        wrongStage.addProperty("step", "underground_ores");
        require(!resolver.apply(origin, "test:stage", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
                NativeFeatureDefinitions.KEY, "/attachments/@test:existing", wrongStage, null))),
            "Stage mismatch rejected");
        for (String json : List.of(
            "{\"biome\":\"missing:biome\"}", "{\"step\":\"not_a_step\"}", "{\"unknown\":true}")) {
            require(!resolver.apply(origin, "test:bad_" + Math.abs(json.hashCode()), List.of(new DefinitionEdit(
                DefinitionEdit.Action.PATCH, NativeFeatureDefinitions.KEY, "/attachments/@test:existing",
                JsonParser.parseString(json), null))), "Invalid target, step or field rejects transaction");
        }

        var duplicate = entry.deepCopy();
        duplicate.addProperty("id", "test:duplicate");
        require(!resolver.apply(origin, "test:duplicate", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD,
                NativeFeatureDefinitions.KEY, "/attachments/@test:duplicate", duplicate, null))),
            "Duplicate feature attachment rejected");
        var configured = JsonParser.parseString("""
            {"id":"test:configured","biome":"minecraft:forest","step":"vegetal_decoration",
             "configuredFeature":"rtg_test:counted_configured","placement":[]}
            """).getAsJsonObject();
        require(!resolver.apply(origin, "test:no_biome_filter", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD,
                NativeFeatureDefinitions.KEY, "/attachments/@test:configured", configured, null))),
            "Configured references must retain a biome filter");
        var resolved = adapter.resolve(resolver.freeze().definitions());
        var runtime = new NativeFeatureAttachments(NativeFeatureAttachmentTest::original, order, resolved);
        require(runtime.settings(forest) == original(forest), "Already attached native feature is a no-op");
        for (int step = 0; step < order.size(); step++) {
            require(runtime.steps().get(step).features().equals(order.get(step).features()), "No duplicate scheduling");
        }

        var shared = new DefinitionResolver(NativeFeatureDefinitions.documents(), List.of(adapter));
        var edits = new ArrayList<DefinitionEdit>();
        for (String target : List.of("forest", "plains")) {
            var added = entry.deepCopy();
            added.addProperty("id", "test:" + target);
            added.addProperty("biome", "minecraft:" + target);
            added.addProperty("placedFeature", "rtg_test:counted");
            edits.add(new DefinitionEdit(DefinitionEdit.Action.ADD, NativeFeatureDefinitions.KEY,
                "/attachments/@test:" + target, added, null));
        }

        require(shared.apply(origin, "test:shared", edits), "Shared reference can serve multiple biomes");
        var sharedRuntime = new NativeFeatureAttachments(NativeFeatureAttachmentTest::original, order,
            adapter.resolve(shared.freeze().definitions()));
        var counted = server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE)
            .getValue(Identifier.parse("rtg_test:counted"));
        int occurrences = 0;
        for (var feature : sharedRuntime.steps().get(9).features()) {
            if (feature == counted) {
                occurrences++;
            }
        }

        require(occurrences == 1, "Shared placed feature gets one native scheduling index");
        require(new NativeFeatureAttachments(NativeFeatureAttachmentTest::original, order, List.of())
            .settings(forest) == original(forest), "Empty attachments retain original settings");
    }

    private record FixedBiome(Holder<Biome> biome) implements BiomeResolver {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {

            return biome;
        }
    }

    private record FixtureChunks(MinecraftServer server) {

        GenerationChunkHolder get(int x, int z) {

            return new FixtureHolder(server.overworld().getChunk(x, z));
        }
    }

    private static final class FixtureHolder extends GenerationChunkHolder {

        private final ChunkAccess chunk;

        FixtureHolder(ChunkAccess chunk) {

            super(chunk.getPos());
            this.chunk = chunk;
        }

        @Override
        public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) {

            return chunk;
        }

        @Override
        public ChunkAccess getChunkIfPresent(ChunkStatus status) {

            return chunk;
        }

        @Override
        public int getTicketLevel() {

            return 31;
        }

        @Override
        public int getQueueLevel() {

            return 31;
        }

        @Override
        protected void addSaveDependency(CompletableFuture<?> future) {

        }
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
