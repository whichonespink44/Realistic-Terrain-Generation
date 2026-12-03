package com.whichonespink.rtg.generation;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Comparator;

import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.mojang.serialization.MapCodec;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;
import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.generation.protection.StructureExposure;

/**
 * Checks structure filtering and single-use piece assembly through the placement policy.
 *
 * <p>Controlled structures and terrain columns exercise bypasses, height limits and water checks.
 * Assertions protect accepted builder and piece identity, random consumption and column-cache
 * lifetime. Retrieving an accepted candidate mustn't run its assembly callback again.</p>
 */
public final class StructurePlacementPolicyTest {

    @GameTest
    public void policyAndAssembly(GameTestHelper test) throws Exception {

        var level = test.getLevel();
        var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        String saved = Files.readString(path);
        try {
            configure(true);
            StructureExposureTest.run();
            var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
                .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow();
            snapshots(level, settings);
            var source = new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings);
            var generator = new Columns(source);
            GenerationPolicyFixture.capture(generator);
            check(GenerationProtection.active(generator), "Complete RTG fixture");
            water(level, generator);
            policy(level, generator);
        }
        finally {
            Files.writeString(path, saved);
            WorldgenConfig.load();
        }

        test.succeed();
    }

    private static void snapshots(ServerLevel level, Holder<NoiseGeneratorSettings> settings)
        throws Exception {

        var sourceA = new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings);
        var sourceB = new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings);
        var generatorA = new Columns(sourceA);
        var generatorB = new Columns(sourceB);
        boolean unboundRejected = false;
        try {
            WorldGenerationPolicies.get(generatorA);
        }
        catch (IllegalStateException expected) {
            unboundRejected = true;
        }

        check(unboundRejected, "Unbound RTG generation cannot silently use global settings");
        sourceA.bindGenerationPolicies(GenerationPolicies.directorsCut());
        sourceB.bindGenerationPolicies(GenerationPolicies.gameplayFriendly());
        configure(false);
        check(WorldGenerationPolicies.get(generatorA).equals(GenerationPolicies.directorsCut()),
            "Changing global defaults does not change active world A");
        check(WorldGenerationPolicies.get(generatorB).equals(GenerationPolicies.gameplayFriendly()),
            "World B has independent generation choices");
        boolean reboundRejected = false;
        try {
            sourceA.bindGenerationPolicies(GenerationPolicies.gameplayFriendly());
        }
        catch (IllegalStateException expected) {
            reboundRejected = true;
        }

        check(reboundRejected, "Active snapshots cannot be rebound");
        var root = Files.createTempDirectory(FabricLoader.getInstance().getGameDir(), "generation-policy-");
        try {
            var saved = WorldGenerationFile.load(root, GenerationPolicies.directorsCut());
            saved.save(GenerationPolicies.gameplayFriendly());
            var reopened = new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings);
            reopened.bindGenerationPolicies(
                WorldGenerationFile.load(root, GenerationPolicies.directorsCut()).policies());
            check(WorldGenerationPolicies.get(new Columns(reopened)).equals(GenerationPolicies.gameplayFriendly()),
                "A reopened generator adopts saved world choices");
            check(WorldGenerationPolicies.get(generatorA).equals(GenerationPolicies.directorsCut()),
                "Saving another snapshot leaves active generation alone");
        }
        finally {
            try (var paths = Files.walk(root)) {
                for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }

        configure(true);
    }

    private static void policy(ServerLevel level, Columns generator) throws Exception {

        for (String id : List.of("mineshaft", "ruined_portal", "shipwreck", "ocean_ruin_cold")) {
            var structure = structure(level, id);
            configure(false);
            var context = context(level, generator);
            var assembly = new Assembly(context, List.of(piece(2)));
            var original = Optional.of(new Structure.GenerationStub(BlockPos.ZERO, assembly));
            try (var ignored = GenerationProtection.structures(Level.OVERWORLD)) {
                check(filter(structure, context, original) == original && assembly.calls == 0,
                    "Disabled policy retains lazy stub: " + id);
            }

            configure(true);
            GenerationPolicyFixture.capture(generator);
            check(filter(structure, context, original) == original && assembly.calls == 0,
                "Direct generation bypasses policy");
            try (var ignored = GenerationProtection.structures(Level.NETHER)) {
                check(filter(structure, context, original) == original && assembly.calls == 0,
                    "Other dimensions bypass policy");
            }

            try (var ignored = GenerationProtection.structures(Level.OVERWORLD)) {
                check(filter(structure, context, Optional.empty()).isEmpty(), "Missing candidate stays empty");
                generator.calls.clear();
                var accepted = filter(structure, context, original).orElseThrow();
                check(assembly.calls == 1 && accepted.position().equals(BlockPos.ZERO),
                    "One assembly and same position");
                check(accepted.getPiecesBuilder() == assembly.builder, "Accepted stub retains builder identity");
                check(accepted.getPiecesBuilder().build().pieces().getFirst() == assembly.pieces.getFirst(),
                    "Repeated retrieval retains exact piece identity");
                check(assembly.calls == 1, "Vanilla retrieval cannot rerun assembly");
                if (id.equals("shipwreck") || id.equals("ocean_ruin_cold")) {
                    check(generator.calls.size() == 5, "Water policy samples five columns");
                    var nextContext = context(level, generator);
                    var next = new Assembly(nextContext, List.of(piece(2)));
                    check(filter(structure, nextContext,
                        Optional.of(new Structure.GenerationStub(BlockPos.ZERO, next))).isPresent()
                        && generator.calls.size() == 10, "Policy creates a fresh cache per candidate");
                    generator.calls.clear();
                    generator.depth = 1;
                    var dryContext = context(level, generator);
                    var dry = new Assembly(dryContext, List.of(piece(2)));
                    check(filter(structure, dryContext,
                            Optional.of(new Structure.GenerationStub(BlockPos.ZERO, dry))).isEmpty()
                            && dry.calls == 1 && generator.calls.size() == 1,
                        "Insufficient water rejects after one assembly and first column");
                    var dryReference = context(level, generator).random();
                    dryReference.nextInt();
                    check(dryContext.random().nextLong() == dryReference.nextLong(),
                        "Rejected water checks consume no extra randomness");
                    generator.depth = 20;
                }
                else {
                    check(generator.calls.isEmpty(), "Height-only policies never sample terrain");
                }

                var reference = context(level, generator).random();
                reference.nextInt();
                check(context.random().nextLong() == reference.nextLong(), "Exactly one assembly random draw");
                var empty = new Assembly(context(level, generator), List.of());
                check(filter(structure, empty.context, Optional.of(new Structure.GenerationStub(BlockPos.ZERO, empty)))
                    .isEmpty() && empty.calls == 1, "Empty assembly rejected once");
            }
        }

        try (var ignored = GenerationProtection.structures(Level.OVERWORLD)) {
            for (String id : List.of("mineshaft", "ruined_portal")) {
                var context = context(level, generator);
                var assembly = new Assembly(context, List.of(new Piece(new BoundingBox(0, 60, 0, 4, 61, 4))));
                check(filter(structure(level, id), context,
                    Optional.of(new Structure.GenerationStub(BlockPos.ZERO, assembly))).isEmpty()
                    && assembly.calls == 1, "Y61 rejected after one assembly");
                var reference = context(level, generator).random();
                reference.nextInt();
                check(context.random().nextLong() == reference.nextLong(),
                    "Rejected assembly retains random consumption");
            }

            var context = context(level, generator);
            var assembly = new Assembly(context, List.of(piece(2)));
            var original = Optional.of(new Structure.GenerationStub(BlockPos.ZERO, assembly));
            check(filter(structure(level, "shipwreck_beached"), context, original).isEmpty()
                && assembly.calls == 0, "Beached shipwreck rejected before assembly");
            check(context.random().nextLong() == context(level, generator).random().nextLong(),
                "Beached rejection consumes no assembly randomness");
            check(filter(structure(level, "village_plains"), context, original) == original
                && assembly.calls == 0, "Unrelated structure keeps lazy stub");
            var inactive = new Columns(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)));
            var inactiveContext = context(level, inactive);
            check(filter(structure(level, "mineshaft"), inactiveContext, original) == original,
                "Non-RTG generator bypasses policy");
        }
    }

    private static void water(ServerLevel level, Columns generator) {

        generator.calls.clear();
        generator.depth = 2;
        var context = context(level, generator);
        var exposure = new StructureExposure(context);
        var small = piece(1);
        check(exposure.openWater(List.of(small)), "Minimum two-block water depth");
        check(generator.calls.equals(List.of("-4,-4", "-4,0", "0,-4", "0,0", "-2,-2")),
            "Corners then centre in original order, including negative coordinates");
        check(!exposure.openWater(List.of(piece(3))) && generator.calls.size() == 5,
            "Same columns reused but greater depth checked again");
        check(new StructureExposure(context).openWater(List.of(small)) && generator.calls.size() == 10,
            "New candidate has fresh columns");
        generator.calls.clear();
        generator.depth = 1;
        check(!new StructureExposure(context).openWater(List.of(small)) && generator.calls.size() == 1,
            "Minimum depth and first-failure short circuit");
        generator.calls.clear();
        generator.depth = 2;
        check(new StructureExposure(context).openWater(Collections.nCopies(256, small))
            && generator.calls.size() == 5, "256 overlapping pieces share five columns");
        generator.calls.clear();
        check(!new StructureExposure(context).openWater(Collections.nCopies(257, small))
            && generator.calls.isEmpty(), "257 pieces rejected before sampling");
        check(!new StructureExposure(context).openWater(List.of()) && generator.calls.isEmpty(),
            "Empty water candidate rejected before sampling");
        check(!new StructureExposure(context).openWater(List.of(piece(level.getHeight() + 1)))
            && generator.calls.isEmpty(), "Excessive piece height rejected before sampling");
        generator.depth = 20;
    }

    private static Optional<Structure.GenerationStub> filter(Structure structure, Structure.GenerationContext context,
                                                             Optional<Structure.GenerationStub> original) throws Exception {

        Method hook = null;
        for (Method method : Structure.class.getDeclaredMethods()) {
            if (method.getName().contains("rtg$exposure")) {
                hook = method;
                break;
            }
        }

        check(hook != null, "Production structure hook is installed");
        hook.setAccessible(true);
        var callback = new CallbackInfoReturnable<Optional<Structure.GenerationStub>>("fixture", true, original);
        hook.invoke(structure, context, callback);
        check(callback.isCancelled() == (callback.getReturnValue() != original),
            "Bypass retains callback state; policy decisions replace the return value");
        return callback.getReturnValue();
    }

    private static Structure structure(ServerLevel level, String id) {

        return level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
            .getValue(Identifier.withDefaultNamespace(id));
    }

    private static Structure.GenerationContext context(ServerLevel level, Columns generator) {

        GenerationPolicyFixture.capture(generator);
        return new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(),
            level.getChunkSource().randomState(), level.getStructureManager(), 1234L, new ChunkPos(0, 0), level,
            StructurePlacementPolicyTest::validBiome);
    }

    private static boolean validBiome(Holder<Biome> biome) {

        return true;
    }

    private static Piece piece(int height) {

        return new Piece(new BoundingBox(-4, 60 - height + 1, -4, 0, 60, 0));
    }

    private static void configure(boolean enabled) throws Exception {

        Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5"),
            "{structures:{suppress_exposed_mineshafts:" + enabled + ",suppress_exposed_ruined_portals:" + enabled
                + ",suppress_exposed_shipwrecks:" + enabled + ",suppress_exposed_ocean_ruins:" + enabled + "}}");
        WorldgenConfig.load();
    }

    private static final class Assembly implements Consumer<StructurePiecesBuilder> {

        private final Structure.GenerationContext context;
        private final List<StructurePiece> pieces;
        private int calls;
        private StructurePiecesBuilder builder;

        private Assembly(Structure.GenerationContext context, List<StructurePiece> pieces) {

            this.context = context;
            this.pieces = pieces;
        }

        @Override
        public void accept(StructurePiecesBuilder builder) {

            calls++;
            context.random().nextInt();
            this.builder = builder;
            for (StructurePiece piece : pieces) {
                builder.addPiece(piece);
            }
        }
    }

    private static final class Piece extends StructurePiece {

        private Piece(BoundingBox box) {

            super(StructurePieceType.JIGSAW, 0, box);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {

        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
                                RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos reference) {

            throw new AssertionError("Policy must not place blocks");
        }
    }

    private static final class Columns extends ChunkGenerator {

        private final List<String> calls = new ArrayList<>();
        private int depth = 20;

        private Columns(BiomeSource source) {

            super(source);
        }

        @Override
        public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState random) {

            calls.add(x + "," + z);
            BlockState[] states = new BlockState[height.getHeight()];
            for (int i = 0; i < states.length; i++) {
                int y = height.getMinY() + i;
                states[i] = Blocks.AIR.defaultBlockState();
                if (y <= 62) {
                    states[i] = Blocks.STONE.defaultBlockState();
                    if (y > 62 - depth) {
                        states[i] = Blocks.WATER.defaultBlockState();
                    }
                }
            }

            return new NoiseColumn(height.getMinY(), states);
        }

        @Override
        protected MapCodec<? extends ChunkGenerator> codec() {

            throw new UnsupportedOperationException();
        }

        @Override
        public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
                                 StructureManager structures, ChunkAccess chunk) {

            throw new UnsupportedOperationException();
        }

        @Override
        public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random,
                                 ChunkAccess chunk) {

            throw new UnsupportedOperationException();
        }

        @Override
        public void spawnOriginalMobs(WorldGenRegion region) {

            throw new UnsupportedOperationException();
        }

        @Override
        public int getGenDepth() {

            return 384;
        }

        @Override
        public int getSeaLevel() {

            return 63;
        }

        @Override
        public int getMinY() {

            return -64;
        }

        @Override
        public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                            StructureManager structures, ChunkAccess chunk) {

            throw new UnsupportedOperationException();
        }

        @Override
        public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState random) {

            throw new AssertionError("Only water columns should be sampled");
        }

        @Override
        public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {

        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
