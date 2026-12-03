package com.whichonespink.rtg;

import java.io.IOException;
import java.nio.file.Files;

import com.whichonespink.rtg.generation.GenerationPolicyFixture;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.PlaceCommand;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.SpringConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.Fluids;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.definition.MarkerDefinitions;
import com.whichonespink.rtg.generation.BuriedPlacementTest;
import com.whichonespink.rtg.generation.LakeExposureTest;
import com.whichonespink.rtg.generation.StructureExposureTest;
import com.whichonespink.rtg.generation.protection.BuriedPlacement;
import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.generation.protection.OutdoorExposure;

/**
 * Exercises generation protection through real worldgen write hooks and native feature placement.
 *
 * <p>Builds controlled exposed and buried fixtures for structures, markers, azalea roots and springs. Checks the
 * config switches and scope cleanup, including the exemption for deliberate command placement.
 */
public final class ExposurePolicyTest {

    public static void run(MinecraftServer server) {

        StructureExposureTest.run();
        var cavity = new OutdoorExposure(new BoundingBox(-4, -4, -4, 4, 4, 4),
            ExposurePolicyTest::closedCave);
        require(!cavity.exposed(BlockPos.ZERO), "Enclosed cave is not outdoor exposure");
        var opening = new OutdoorExposure(new BoundingBox(-4, -4, -4, 4, 4, 4),
            ExposurePolicyTest::openCave);
        require(opening.exposed(BlockPos.ZERO), "Horizontal opening under a roof is rejected");
        var level = server.overworld();
        var cache = StaticCache2D.<GenerationChunkHolder>create(3, 3, 1,
            (x, z) -> new FixtureHolder(level.getChunk(x, z)));
        var region = new WorldGenRegion(level, cache, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES),
            level.getChunk(3, 3));

        prepareSurface(region);

        var bounds = new BoundingBox(48, level.getMinY(), 48, 63, level.getMaxY() - 1, 63);
        var exposed = new BlockPos(52, 201, 52);
        var buried = exposed.atY(197);
        var skin = exposed.atY(200);
        var scope = new BuriedPlacement(region, bounds, true, false);
        try (scope) {
            require(!region.setBlock(exposed, Blocks.BRICKS.defaultBlockState(), 2),
                "Actual worldgen write hook rejects exposed template blocks");
            require(!region.setBlock(skin, Blocks.AIR.defaultBlockState(), 2), "Surface excavation is rejected");
            require(region.setBlock(buried, Blocks.BRICKS.defaultBlockState(), 2), "Buried template blocks survive");
        }

        require(BuriedPlacement.current() == null, "Placement scope clears after generation");
        scope.finish();
        require(region.getBlockState(exposed).isAir(), "No exposed tower remains");
        require(region.getBlockState(buried).is(Blocks.BRICKS), "Buried geometry remains");
        require(region.getBlockState(skin).is(Blocks.SUSPICIOUS_GRAVEL), "Marker replaces ground without a mound");
        require(region.getBlockEntity(skin) instanceof BrushableBlockEntity, "Marker owns archaeology block entity");
        var nbt = region.getBlockEntity(skin).saveWithFullMetadata(level.registryAccess());
        require(nbt.toString().contains("minecraft:archaeology/trail_ruins_common"), "Native marker loot persisted");
        var noMarker = new BuriedPlacement(region, bounds, false, false);
        try (noMarker) {
            region.setBlock(exposed.offset(2, 0, 0), Blocks.BRICKS.defaultBlockState(), 2);
            region.setBlock(buried.offset(2, 0, 0), Blocks.BRICKS.defaultBlockState(), 2);
        }

        noMarker.finish();
        require(region.getBlockState(skin.offset(2, 0, 0)).is(Blocks.STONE), "Marker-off retains natural ground");
        var sulfur = new BuriedPlacement(region, bounds, true, true);
        try (sulfur) {
            region.setBlock(exposed.offset(4, 0, 0), Blocks.SULFUR.defaultBlockState(), 2);
            region.setBlock(buried.offset(4, 0, 0), Blocks.SULFUR.defaultBlockState(), 2);
        }

        sulfur.finish();
        require(region.getBlockState(exposed.offset(4, 0, 0)).is(Blocks.SULFUR_SPIKE),
            "Optional sulfur marker is one spike");
        require(region.getBlockState(skin.offset(4, 0, 0)).is(Blocks.STONE),
            "Sulfur marker needs no replacement platform");
        BuriedPlacementTest.run(region);
        LakeExposureTest.run(region);
        prepareSurface(region);
        springSwitches(server, region);
        MarkerDefinitionTest.run();
        naturalBoundaries(server, region);
        azaleaRoots(server, region);
        try {
            AzaleaAirTest.run(server, region);
        }
        catch (Exception exception) {
            throw new AssertionError(exception);
        }

        System.out.println("SMOKE PASS: enclosure, worldgen clipping, marker loot, sulfur spike and spring switches");
    }

    private static void prepareSurface(WorldGenRegion region) {

        var level = region.getLevel();

        // An isolated high slab gives an exact, inspectable surface and buried envelope.
        for (int x = 47; x <= 64; x++) {
            for (int z = 47; z <= 64; z++) {
                for (int y = 194; y <= 202; y++) {
                    level.setBlock(new BlockPos(x, y, z), y <= 200 ? Blocks.STONE.defaultBlockState()
                        : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    private static void naturalBoundaries(MinecraftServer server, WorldGenRegion region) {

        var level = server.overworld();
        var generator = level.getChunkSource().getGenerator();
        require(GenerationProtection.natural(region, generator), "Natural Overworld features use policies");
        require(!GenerationProtection.natural(level, generator), "Live-world placement bypasses policies");
        require(!GenerationProtection.naturalStructures(generator), "Direct structure generation is exempt");
        try (var outer = GenerationProtection.structures(Level.OVERWORLD)) {
            require(GenerationProtection.naturalStructures(generator), "Natural structure pass uses policies");
            try (var inner = GenerationProtection.structures(Level.NETHER)) {
                require(!GenerationProtection.naturalStructures(generator), "Other dimensions are exempt");
            }

            require(GenerationProtection.naturalStructures(generator), "Nested scopes restore their dimension");
        }

        require(!GenerationProtection.naturalStructures(generator), "Structure scope clears after generation");
        try {
            try (var ignored = GenerationProtection.structures(Level.OVERWORLD)) {
                throw new IllegalStateException("Fixture failure");
            }
        }
        catch (IllegalStateException expected) {
            require(!GenerationProtection.naturalStructures(generator), "Failed generation clears its scope");
        }

        var pos = new BlockPos(56, 210, 56);
        prepareSpring(region, pos);
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .get(Identifier.withDefaultNamespace("spring_lava_overworld")).orElseThrow();
        try {
            CommandSourceStack source = server.createCommandSourceStack().withLevel(level).withSuppressedOutput();
            require(PlaceCommand.placeFeature(source, feature, pos) == 1,
                "Deliberate /place feature bypasses exposed spring suppression");
            require(level.getBlockState(pos).is(Blocks.LAVA), "Command retains its placed lava");
        }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
            throw new AssertionError("Deliberate spring command failed", exception);
        }

        System.out.println("SMOKE PASS: natural generation boundaries and deliberate spring command");
    }

    private static void azaleaRoots(MinecraftServer server, WorldGenRegion region) {

        var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        var level = server.overworld();
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .getValue(Identifier.withDefaultNamespace("rooted_azalea_tree"));
        var marker = MarkerDefinitions.forLevel(region).azalea();
        require(marker.block().is(Blocks.COARSE_DIRT) && marker.radius() == 1,
            "World startup binds pack marker definitions");
        try {
            String saved = Files.readString(path);
            try {
                for (boolean markerOff : new boolean[]{false, true}) {
                    for (var ground : new BlockState[]{Blocks.GRASS_BLOCK.defaultBlockState(),
                        Blocks.MOSS_BLOCK.defaultBlockState()}) {
                        Files.writeString(path, "{features:{suppress_azalea_tree_gen:true,suppress_azalea_marker:"
                            + markerOff + "}}");
                        WorldgenConfig.load();
                        GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                        for (int x = 49; x <= 63; x++) {
                            for (int z = 49; z <= 63; z++) {
                                for (int y = 190; y <= 216; y++) {
                                    BlockState state = Blocks.AIR.defaultBlockState();
                                    if (y >= 195 && y < 200) {
                                        state = Blocks.STONE.defaultBlockState();
                                    }
                                    else if (y == 200) {
                                        state = ground;
                                    }

                                    level.setBlock(new BlockPos(x, y, z), state, 2);
                                }
                            }
                        }

                        feature.place(region, level.getChunkSource().getGenerator(), RandomSource.create(123),
                            new BlockPos(56, 194, 56));
                        int roots = 0;
                        for (int x = 52; x <= 60; x++) {
                            for (int z = 52; z <= 60; z++) {
                                for (int y = 195; y < 200; y++) {
                                    if (region.getBlockState(new BlockPos(x, y, z)).is(Blocks.ROOTED_DIRT)) {
                                        roots++;
                                    }
                                }
                            }
                        }

                        require(roots > 0, "Buried azalea roots survive disabled or unsuitable markers");
                        require(region.getBlockState(new BlockPos(56, 201, 56)).isAir(), "Tree remains suppressed");
                        boolean markerExpected = !markerOff && ground.is(Blocks.GRASS_BLOCK);
                        require(region.getBlockState(new BlockPos(56, 200, 56)).equals(marker.block())
                            == markerExpected, "Azalea marker is independent of underground roots");
                    }
                }
            }
            finally {
                Files.writeString(path, saved);
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
            }
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }

        System.out.println("SMOKE PASS: buried azalea roots with enabled, disabled and unsuitable markers");
    }

    private static BlockState closedCave(BlockPos pos) {

        return Math.abs(pos.getX()) <= 1 && Math.abs(pos.getY()) <= 1 && Math.abs(pos.getZ()) <= 1
            ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState();
    }

    private static BlockState openCave(BlockPos pos) {

        return pos.getY() == 0 && pos.getZ() == 0 ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState();
    }

    private static void springSwitches(MinecraftServer server, WorldGenRegion region) {

        var path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        try {
            String saved = Files.readString(path);
            try {
                var generator = server.overworld().getChunkSource().getGenerator();
                trailSwitches(server, region, path);
                sulfurSwitches(server, region, path);
                var config = new SpringConfiguration(Fluids.LAVA.defaultFluidState(), true, 4, 1,
                    HolderSet.direct(Blocks.STONE.builtInRegistryHolder()));
                var pos = new BlockPos(60, 197, 60);
                prepareSpring(region, pos);
                require(!Feature.SPRING.place(new FeaturePlaceContext<>(Optional.empty(), region, generator,
                    RandomSource.create(23), pos, config)), "Enabled height protection rejects high lava springs");
                Files.writeString(path, "{features:{suppress_exposed_lava_springs:false}}");
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                require(Feature.SPRING.place(new FeaturePlaceContext<>(Optional.empty(), region, generator,
                    RandomSource.create(23), pos, config)), "Disabled protection restores native lava spring");
                require(region.getBlockState(pos).is(Blocks.LAVA), "No blanket lava-to-stone conversion remains");
                Files.writeString(path, saved);
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                var underground = pos.atY(40);
                prepareSpring(region, underground);
                require(Feature.SPRING.place(new FeaturePlaceContext<>(Optional.empty(), region, generator,
                    RandomSource.create(23), underground, config)), "Underground lava springs remain eligible");
                var water = new SpringConfiguration(Fluids.WATER.defaultFluidState(), true, 4, 1,
                    HolderSet.direct(Blocks.STONE.builtInRegistryHolder()));
                prepareSpring(region, underground);
                require(Feature.SPRING.place(new FeaturePlaceContext<>(Optional.empty(), region, generator,
                    RandomSource.create(23), underground, water)), "Underground water springs are restored");
            }
            finally {
                Files.writeString(path, saved);
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
            }
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void trailSwitches(MinecraftServer server, WorldGenRegion region, Path path)
        throws IOException {

        var level = server.overworld();
        var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
            .getValue(Identifier.withDefaultNamespace("trail_ruins"));
        var piece = new FixturePiece();
        var start = new StructureStart(structure, new ChunkPos(3, 3), 0,
            new PiecesContainer(List.of(piece)));
        var chunk = new BoundingBox(48, level.getMinY(), 48, 63, level.getMaxY() - 1, 63);
        var manager = new StructureManager(level,
            new WorldOptions(23, true, false), null) {

            @Override
            public List<StructureStart> startsForStructure(
                ChunkPos pos, Predicate<Structure> predicate) {

                return List.of(start);
            }
        };
        for (boolean suppress : new boolean[]{true, false}) {
            for (boolean marker : new boolean[]{true, false}) {
                Files.writeString(path, "{structures:{suppress_exposed_trail_ruins:" + suppress
                    + ",suppress_trail_ruins_marker:" + marker + "}}");
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                region.setBlock(new BlockPos(50, 201, 50), Blocks.AIR.defaultBlockState(), 2);
                region.setBlock(new BlockPos(50, 200, 50), Blocks.STONE.defaultBlockState(), 2);
                region.setBlock(new BlockPos(50, 197, 50), Blocks.STONE.defaultBlockState(), 2);
                var beard = Beardifier.forStructuresInChunk(manager, new ChunkPos(3, 3));
                require((beard == Beardifier.EMPTY) == suppress,
                    "Trail burial adaptation follows its own switch");
                start.placeInChunk(region, manager, level.getChunkSource().getGenerator(), RandomSource.create(91),
                    chunk, new ChunkPos(3, 3));
                require(region.getBlockState(new BlockPos(50, 197, 50)).is(Blocks.BRICKS),
                    "All marker modes retain buried structure blocks");
                require(region.getBlockState(new BlockPos(50, 201, 50)).isAir() == suppress,
                    "Normal mode restores exposed structure blocks");
                require(region.getBlockState(new BlockPos(50, 200, 50)).is(Blocks.SUSPICIOUS_GRAVEL)
                    == (suppress && !marker), "Trail marker truth table");
            }
        }

        // Restore default policy for the following spring checks.
        Files.writeString(path, "{}");
        WorldgenConfig.load();
        GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
        level.setBlock(new BlockPos(50, 201, 50), Blocks.AIR.defaultBlockState(), 2);
        start.placeInChunk(level, manager, level.getChunkSource().getGenerator(), RandomSource.create(91),
            chunk, new ChunkPos(3, 3));
        require(level.getBlockState(new BlockPos(50, 201, 50)).is(Blocks.BRICKS),
            "Direct live-world structure placement keeps its exposed pieces");
    }

    private static void sulfurSwitches(MinecraftServer server, WorldGenRegion region, Path path)
        throws IOException {

        var level = server.overworld();
        var feature = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
            .getValue(Identifier.withDefaultNamespace("sulfur_spring"));
        var origin = new BlockPos(56, 201, 56);
        for (boolean suppress : new boolean[]{true, false}) {
            for (boolean marker : new boolean[]{true, false}) {
                Files.writeString(path, "{features:{suppress_exposed_sulfur_springs:" + suppress
                    + ",suppress_sulfur_springs_marker:" + marker + "}}");
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
                for (int x = 42; x <= 70; x++) {
                    for (int z = 42; z <= 70; z++) {
                        for (int y = 180; y <= 215; y++) {
                            region.setBlock(new BlockPos(x, y, z), y <= 200 ? Blocks.STONE.defaultBlockState()
                                : Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }

                feature.place(region, level.getChunkSource().getGenerator(), RandomSource.create(123), origin);
                require(BuriedPlacement.current() == null, "Native sulfur scope clears");
                int buried = 0;
                int surfaceChanges = 0;
                int spikes = 0;
                for (int x = 42; x <= 70; x++) {
                    for (int z = 42; z <= 70; z++) {
                        for (int y = 180; y <= 215; y++) {
                            var state = region.getBlockState(new BlockPos(x, y, z));
                            if (y < 199 && !state.is(Blocks.STONE)) {
                                buried++;
                            }

                            if (y >= 199 && !(y <= 200 ? state.is(Blocks.STONE) : state.isAir())) {
                                surfaceChanges++;
                                if (state.is(Blocks.SULFUR_SPIKE)) {
                                    spikes++;
                                }
                            }
                        }
                    }
                }

                require(buried > 0, "Actual native sulfur template keeps buried content");
                if (suppress) {
                    int expected = marker ? 0 : 1;
                    require(surfaceChanges == expected && spikes == expected,
                        "Native sulfur surface is preserved with only the optional single spike");
                }
                else {
                    require(surfaceChanges > 1, "Disabled sulfur suppression restores native surface treatment");
                }
            }
        }

        Files.writeString(path, "{}");
        WorldgenConfig.load();
        GenerationPolicyFixture.capture(server.overworld().getChunkSource().getGenerator());
    }

    private static final class FixturePiece extends StructurePiece {

        FixturePiece() {

            super(StructurePieceType.JIGSAW, 0,
                new BoundingBox(50, 197, 50, 52, 201, 52));
        }

        @Override
        protected void addAdditionalSaveData(
            StructurePieceSerializationContext context,
            CompoundTag tag) {

        }

        @Override
        public void postProcess(WorldGenLevel level,
                                StructureManager manager, ChunkGenerator generator,
                                RandomSource random, BoundingBox bounds, ChunkPos chunk, BlockPos reference) {

            level.setBlock(new BlockPos(50, 201, 50), Blocks.BRICKS.defaultBlockState(), 2);
            level.setBlock(new BlockPos(50, 197, 50), Blocks.BRICKS.defaultBlockState(), 2);
        }
    }

    private static void prepareSpring(WorldGenRegion region, BlockPos pos) {

        region.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        for (var direction : Direction.values()) {
            region.setBlock(pos.relative(direction), Blocks.STONE.defaultBlockState(), 2);
        }

        region.setBlock(pos.east(), Blocks.AIR.defaultBlockState(), 2);
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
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
}

