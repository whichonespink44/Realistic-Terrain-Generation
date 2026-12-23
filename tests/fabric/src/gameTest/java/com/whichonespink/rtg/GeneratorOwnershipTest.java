package com.whichonespink.rtg;

import java.util.List;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

public final class GeneratorOwnershipTest {

    @GameTest
    public void densityOwnership(GameTestHelper test) {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS);
        var vanilla = registry.getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var key = ResourceKey.create(Registries.NOISE_SETTINGS, Rtg.id("baseline_v1/terrain"));
        var rtg = registry.getOrThrow(key);
        checkBoundary(test, vanilla, Blocks.AIR);

        boolean disabled = Boolean.getBoolean("rtg.disableDensityGraphMapping")
            || Boolean.getBoolean("rtg.disableChunkDensityCache") || Boolean.getBoolean("rtg.disableConstantChains");
        checkBoundary(test, rtg, disabled ? Blocks.AIR : Blocks.STONE);
        test.succeed();
    }

    private static void checkBoundary(GameTestHelper test, Holder.Reference<NoiseGeneratorSettings> registered,
                                      Block expected) {

        var level = test.getLevel();
        var access = level.registryAccess();
        var ops = RegistryOps.create(JsonOps.INSTANCE, access);
        var reference = NoiseGeneratorSettings.CODEC.encodeStart(ops, registered).getOrThrow();
        String id = registered.key().identifier().toString();
        test.assertTrue(reference.isJsonPrimitive() && id.equals(reference.getAsString()),
            "Registered settings save by ID");
        var restored = NoiseGeneratorSettings.CODEC.parse(ops, reference).getOrThrow();
        test.assertTrue(restored.is(registered.key()), "Reload preserves generator ownership");
        var template = restored.value();

        // TerraBlender can wrap live surface rules in a runtime-only codec. Only the router needs editing.
        var json = NoiseRouter.CODEC.encodeStart(ops, template.noiseRouter()).getOrThrow().getAsJsonObject();

        // At Y80 native (0.5 + 0.2) - 0.7 is zero. Folding the additions makes it positive.
        var density = JsonParser.parseString("""
            {"type":"minecraft:add","argument1":-0.7,
             "argument2":{"type":"minecraft:add","argument1":0.2,
               "argument2":{"type":"minecraft:y_clamped_gradient","from_y":0,"to_y":160,"from_value":1,"to_value":0}}}
            """);
        json.add("final_density", density);
        var router = NoiseRouter.CODEC.parse(ops, json).getOrThrow();
        var settings = new NoiseGeneratorSettings(template.noiseSettings(), template.defaultBlock(),
            template.defaultFluid(), router, template.surfaceRule(), template.spawnTarget(), template.seaLevel(),
            template.disableMobGeneration(), false, false, template.useLegacyRandomSource());
        var source = new FixedBiomeSource(access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        var generator = new NoiseBasedChunkGenerator(source, Holder.direct(settings));
        var random = RandomState.create(settings, access.lookupOrThrow(Registries.NOISE), 1234567L);
        var pos = new ChunkPos(-174, 92);
        var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, level, PalettedContainerFactory.create(access), null);
        var future = generator.fillFromNoise(Blender.empty(), random, level.structureManager(), chunk);
        level.getServer().managedBlock(future::isDone);
        future.join();

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                var block = new BlockPos(pos.getMinBlockX() + x, 80, pos.getMinBlockZ() + z);
                test.assertTrue(chunk.getBlockState(block).is(expected), "Expected " + expected + " at " + block);
            }
        }
    }

    @GameTest
    public void generatorOwnership(GameTestHelper test) throws Exception {

        var access = test.getLevel().registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS);
        var original = new FixedBiomeSource(access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        for (String id : List.of("overworld", "amplified", "large_biomes", "nether", "end", "caves", "floating_islands")) {
            var key = ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.withDefaultNamespace(id));
            checkUnchanged(test, original, settings.getOrThrow(key), id);
        }

        var vanilla = settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        checkUnchanged(test, original, Holder.direct(vanilla), "Direct settings");
        var custom = unbound(Identifier.parse("example:custom"));
        test.assertTrue(RtgBiomeSource.select(original, custom) == original, "Unbound custom settings");
        var bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
        bind.setAccessible(true);
        bind.invoke(custom, vanilla);
        checkUnchanged(test, original, custom, "Bound custom settings");

        var id = Rtg.id("baseline_v1/terrain");
        test.assertTrue(RtgBiomeSource.select(original, unbound(id)) instanceof RtgBiomeSource,
            "RTG settings select placement before binding");
        var registered = settings.getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, id));
        var generator = new NoiseBasedChunkGenerator(original, registered);
        test.assertTrue(generator.getBiomeSource() instanceof RtgBiomeSource && GenerationProtection.active(generator),
            "Registered RTG settings opt into placement and protection");

        var direct = Holder.direct(registered.value());
        var explicit = new RtgBiomeSource(original, direct);
        var temporary = new NoiseBasedChunkGenerator(explicit, direct);
        test.assertTrue(temporary.getBiomeSource() == explicit && GenerationProtection.active(temporary),
            "Direct settings retain an explicit RTG source");
        test.succeed();
    }

    private static Holder.Reference<NoiseGeneratorSettings> unbound(Identifier id) {

        return Holder.Reference.createStandAlone(new HolderOwner<NoiseGeneratorSettings>() {

        }, ResourceKey.create(Registries.NOISE_SETTINGS, id));
    }

    private static void checkUnchanged(GameTestHelper test, BiomeSource original,
                                       Holder<NoiseGeneratorSettings> settings, String label) {

        var generator = new NoiseBasedChunkGenerator(original, settings);
        test.assertTrue(generator.getBiomeSource() == original, label + " keeps its original biome source");
        test.assertTrue(!GenerationProtection.active(generator), label + " bypasses RTG protection");
    }

    @GameTest
    public void previewOwnership(GameTestHelper test) throws Exception {

        var access = test.getLevel().registryAccess();
        var biomes = access.lookupOrThrow(Registries.BIOME);
        var original = new FixedBiomeSource(biomes.getOrThrow(Biomes.PLAINS));
        var key = ResourceKey.create(Registries.NOISE_SETTINGS, Rtg.id("baseline_v1/terrain"));
        var holder = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key);
        var preview = new TerrainSampler(access, original, 42L, holder.value());
        test.assertTrue(preview.generator().getBiomeSource() instanceof RtgBiomeSource,
            "Preview with direct noise settings uses RTG placement");

        var live = new RtgBiomeSource(original, holder, biomes);
        live.bindPlacement(PlacementDefinitions.baseline(), access.lookupOrThrow(Registries.BIOME), 1234);
        live.applyWorldSettings(new WorldLayoutSettings(true, "forest"));
        var tuning = GenerationSettings.completePreset().withWorld(new WorldLayoutSettings(true, "desert"));
        var forced = new TerrainSampler(access, live, 42L, tuning);
        test.assertTrue(forced.biome(0, 64, 0).equals("minecraft:desert"), "Preview uses the selected biome");
        test.assertTrue("minecraft:forest".equals(live.forcedBiome()), "Preview leaves live biome selection intact");
        test.succeed();
    }
}
