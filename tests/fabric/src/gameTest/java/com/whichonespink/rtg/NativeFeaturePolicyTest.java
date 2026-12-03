package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.config.ExposurePolicies;
import com.whichonespink.rtg.config.FeaturePolicies;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldgenSettings;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeaturePolicy;
import com.whichonespink.rtg.decoration.nativefeature.VanillaDecorationBaseline;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Checks native feature suppression against a frozen vanilla baseline and controlled recipe policies.
 *
 * <p>Includes calls without a decoration context or recognised feature identity, and tracks biome reads so early
 * bypasses don't start querying world state unnecessarily.
 */
public final class NativeFeaturePolicyTest {

    private static final String BIOME = "minecraft:plains";
    private static final String BASELINE = "minecraft:trees_plains";
    private static final BlockPos POSITION = new BlockPos(3, 80, 7);

    @GameTest
    public void suppression(GameTestHelper test) throws ReflectiveOperationException {

        var previous = ChunkDecorationContext.CURRENT.get();
        var settingsField = WorldgenConfig.class.getDeclaredField("current");
        settingsField.setAccessible(true);
        var savedSettings = WorldgenConfig.current();
        var world = new BiomeWorld(test);
        test.assertTrue(VanillaDecorationBaseline.contains(BIOME, BASELINE), "The fixture is in the frozen baseline");
        try {
            for (boolean restore : List.of(false, true)) {
                boolean suppress = !restore;
                var features = new FeaturePolicies(suppress, suppress, suppress, true, true, true, true, suppress);
                var exposure = new ExposurePolicies(suppress, suppress, suppress, true, true);
                settingsField.set(null, new WorldgenSettings(savedSettings.suppressAzaleaTreeGen(),
                    savedSettings.suppressAzaleaMarker(), savedSettings.worldCreation(),
                    savedSettings.biomeExclusions(),
                    features, savedSettings.structures(), exposure));
                for (int stage : new int[]{-1, 0, 2, 8, 9, 10}) {
                    for (String feature : List.of(BASELINE, "other:trees_plains", "minecraft:unknown_addition",
                        "minecraft:disk_sand", "minecraft:spring_water", "minecraft:sulfur_spring")) {
                        for (int mode = 0; mode < 4; mode++) {
                            for (int override = -1; override <= 1; override++) {
                                boolean vanilla = (mode & 1) != 0;
                                boolean all = (mode & 2) != 0;
                                Map<String, Boolean> overrides = Map.of();
                                if (override >= 0) {
                                    overrides = Map.of(feature, override == 1);
                                }

                                var recipe = new BiomeRecipe(vanilla, all, overrides, List.of());
                                var frame = frame(world, new RecipeBook(1, Map.of(BIOME, recipe)), feature, stage);
                                ChunkDecorationContext.CURRENT.set(frame);
                                boolean eligibleStage = stage == 2 || stage == 9;
                                boolean restored = feature.equals("minecraft:sulfur_spring")
                                    || restore && (feature.equals("minecraft:disk_sand")
                                    || feature.equals("minecraft:spring_water"));
                                boolean baseline = feature.equals(BASELINE);
                                boolean expected = true;
                                if (eligibleStage && !restored && (stage != 2 || baseline)) {
                                    if (override >= 0) {
                                        expected = override == 1;
                                    }
                                    else {
                                        expected = !all && !(vanilla && baseline);
                                    }
                                }

                                int reads = 0;
                                if (eligibleStage && !restored) {
                                    reads = 1;
                                }

                                check(test, world, expected, reads,
                                    feature + " / stage " + stage + " / mode " + mode + " / override " + override);
                            }
                        }
                    }
                }
            }

            var deny = new BiomeRecipe(true, true, Map.of(BASELINE, false), List.of());
            var book = new RecipeBook(1, Map.of(BIOME, deny));
            ChunkDecorationContext.CURRENT.remove();
            check(test, world, true, 0, "No context bypasses suppression without sampling the biome");
            ChunkDecorationContext.CURRENT.set(frame(world, book, null, 9));
            check(test, world, true, 0, "Unknown feature identity bypasses suppression without sampling the biome");
            ChunkDecorationContext.CURRENT.set(frame(world, RecipeBook.empty(), BASELINE, 9));
            check(test, world, true, 1, "Missing biome recipes inherit permission");
            ChunkDecorationContext.CURRENT.set(frame(world, book, BASELINE, 9));
            world.available = false;
            check(test, world, false, 1, "An unavailable zoom neighbour still uses the biome recipe");
            test.assertTrue(world.fallbackReads == 1, "Missing neighbours use the generator without loading chunks");
            world.available = true;
            world.biome = Holder.direct(world.biome.value());
            check(test, world, true, 1, "An unkeyed biome uses the empty recipe fallback");
        }
        finally {
            settingsField.set(null, savedSettings);
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        test.succeed();
    }

    @GameTest
    public void surfaceFormations(GameTestHelper test) {

        var previous = ChunkDecorationContext.CURRENT.get();
        var world = new BiomeWorld(test);
        try {
            for (var key : List.of(Biomes.ICE_SPIKES, Biomes.DESERT, Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN)) {
                String biome = key.identifier().toString();
                world.biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key);
                for (String feature : BiomeRecipe.surfaceStructures(biome)) {
                    for (boolean bulk : List.of(false, true)) {
                        var recipe = new BiomeRecipe(bulk, bulk, Map.of(), List.of());
                        ChunkDecorationContext.CURRENT.set(frame(world,
                            new RecipeBook(1, Map.of(biome, recipe)), feature, 4));
                        check(test, world, true, 1, "Existing bulk settings retain " + feature);
                        for (boolean enabled : List.of(false, true)) {
                            var selected = recipe.toggle(feature, enabled).mode(!bulk, !bulk);
                            ChunkDecorationContext.CURRENT.set(frame(world,
                                new RecipeBook(1, Map.of(biome, selected)), feature, 4));
                            check(test, world, enabled, 1, "Individual surface formation toggle " + feature);
                            test.assertTrue(selected.allows("minecraft:plains", feature, 4),
                                "Formation control is limited to the audited biome");
                        }
                    }
                }
            }

            var denied = new BiomeRecipe(true, true, Map.of("other:formation", false), List.of());
            ChunkDecorationContext.CURRENT.set(frame(world,
                new RecipeBook(1, Map.of("minecraft:deep_frozen_ocean", denied)), "other:formation", 4));
            check(test, world, true, 0, "Unknown surface structures bypass without biome sampling");
        }
        finally {
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        test.succeed();
    }

    @GameTest
    public void partiallyGeneratedNeighbour(GameTestHelper test) {

        var level = test.getLevel();
        var centre = level.getChunkAt(test.absolutePos(BlockPos.ZERO));
        var step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        int radius = step.directDependencies().getRadiusOf(ChunkStatus.BIOMES);
        var cache = StaticCache2D.<GenerationChunkHolder>create(centre.getPos().x(), centre.getPos().z(),
            radius + 1, NativeFeaturePolicyTest::missingHolder);
        var region = new WorldGenRegion(level, cache, step, centre);
        var selection = new SelectedBiome(level.registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS));
        var zoom = region.getBiomeManager().withDifferentSource(selection);
        BlockPos position = null;
        int edgeX = centre.getPos().getMinBlockX() + radius * 16 + 15;
        int edgeZ = centre.getPos().getMinBlockZ();
        for (int y = 64; y < 96 && position == null; y++) {
            for (int z = edgeZ; z < edgeZ + 16; z++) {
                var candidate = new BlockPos(edgeX, y, z);
                zoom.getBiome(candidate);
                int chunkX = QuartPos.toSection(selection.sample.getX());
                int chunkZ = QuartPos.toSection(selection.sample.getZ());
                if (centre.getPos().getChessboardDistance(chunkX, chunkZ) > radius) {
                    position = candidate;
                    break;
                }
            }
        }

        test.assertTrue(position != null, "Biome zoom crosses the biome-ready dependency boundary");
        int qx = selection.sample.getX();
        int qy = selection.sample.getY();
        int qz = selection.sample.getZ();
        test.assertTrue(region.hasChunk(QuartPos.toSection(qx), QuartPos.toSection(qz)),
            "The outer chunk exists as a structure dependency");
        boolean rejected = false;
        try {
            region.getBiome(position);
        }
        catch (ReportedException expected) {
            rejected = expected.getCause() instanceof IllegalStateException;
        }

        test.assertTrue(rejected, "The original lookup reproduces the world generation exception");
        String biome = region.getUncachedNoiseBiome(qx, qy, qz).unwrapKey().orElseThrow().identifier().toString();
        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            for (boolean allow : new boolean[]{false, true}) {
                var recipe = new BiomeRecipe(false, false, Map.of("other:boundary_feature", allow), List.of());
                var frame = new ChunkDecorationContext(new RecipeBook(1, Map.of(biome, recipe)), region,
                    centre.getPos().getWorldPosition());
                frame.feature = "other:boundary_feature";
                frame.stage = 9;
                ChunkDecorationContext.CURRENT.set(frame);
                test.assertTrue(NativeFeaturePolicy.allowed(region, position) == allow,
                    "The actual region boundary preserves both allow and deny recipe decisions");
            }
        }
        finally {
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        test.succeed();
    }

    private static GenerationChunkHolder missingHolder(int x, int z) {

        return null;
    }

    private static final class SelectedBiome implements BiomeManager.NoiseBiomeSource {

        private final Holder<Biome> biome;
        private BlockPos sample;

        private SelectedBiome(Holder<Biome> biome) {

            this.biome = biome;
        }

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            sample = new BlockPos(x, y, z);
            return biome;
        }
    }

    private static ChunkDecorationContext frame(BiomeWorld world, RecipeBook book, String feature, int stage) {

        var frame = new ChunkDecorationContext(book, world.level, BlockPos.ZERO,
            GenerationPolicies.fromDefaults(WorldgenConfig.current()));
        frame.feature = feature;
        frame.stage = stage;
        return frame;
    }

    private static void check(GameTestHelper test, BiomeWorld world, boolean expected, int reads, String message) {

        world.reads = 0;
        test.assertTrue(NativeFeaturePolicy.allowed(world.level, POSITION) == expected, message);
        test.assertTrue(world.reads == reads, "Biome read count: " + message);
    }

    private static final class BiomeWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private Holder<Biome> biome;
        private int reads;
        private int fallbackReads;
        private boolean available = true;
        private BlockPos expectedSample;

        private BiomeWorld(GameTestHelper test) {

            biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
            new BiomeManager(this::captureSample, 1234L).getBiome(POSITION);
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            switch (method.getName()) {
                case "getBiomeManager":
                    return new BiomeManager(this::unexpectedBiome, 1234L);
                case "hasChunk":
                    return available;
                case "getNoiseBiome":
                    if (!available) {
                        throw new AssertionError("Unavailable chunk must not be read");
                    }

                    checkSample(arguments);
                    reads++;
                    return biome;
                case "getUncachedNoiseBiome":
                    fallbackReads++;
                    checkSample(arguments);
                    reads++;
                    return biome;
                default:
                    throw new AssertionError("Unexpected world access: " + method.getName());
            }
        }

        private Holder<Biome> captureSample(int x, int y, int z) {

            expectedSample = new BlockPos(x, y, z);
            return biome;
        }

        private void checkSample(Object[] arguments) {

            var actual = new BlockPos((int) arguments[0], (int) arguments[1], (int) arguments[2]);
            if (!expectedSample.equals(actual)) {
                throw new AssertionError("Biome zoom coordinates changed: " + actual);
            }
        }

        private Holder<Biome> unexpectedBiome(int x, int y, int z) {

            throw new AssertionError("The bounded biome source must replace the original source");
        }

    }
}
