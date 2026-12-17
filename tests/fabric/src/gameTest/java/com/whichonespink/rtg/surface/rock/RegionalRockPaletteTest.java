package com.whichonespink.rtg.surface.rock;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import com.whichonespink.rtg.BaselineGenerationTest;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.DefinitionSnapshot;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SnowLineSettings;
import com.whichonespink.rtg.surface.TerrestrialSurface;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;
import com.whichonespink.rtg.surface.water.OceanFloorMaterials;
import com.whichonespink.rtg.surface.water.OceanSurfaceRule;
import com.whichonespink.rtg.terrain.TerrainCompilation;

public final class RegionalRockPaletteTest {

    @GameTest
    public void badlandsStrataDefinitions(GameTestHelper test) throws IOException {

        var baseline = BaselineGenerationTest.approvedSettings();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var key = new DefinitionKey("rtg:surface", "rtg:settings");
        var resolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:badlands");
        String path = "/ground/features/minecraft:badlands/strata";
        var layers = JsonParser.parseString(
            "[{block:'minecraft:calcite',thickness:2},{block:'minecraft:tuff',thickness:3}]");
        var replace = new DefinitionEdit(DefinitionEdit.Action.REPLACE, key, path + "/layers", layers, null);
        test.assertTrue(resolver.apply(origin, "test:layers", List.of(replace)), "Ordered strata replacement accepted");

        var cover = JsonParser.parseString("{top:'minecraft:sand',filler:'minecraft:sandstone'}");
        var patch = new DefinitionEdit(DefinitionEdit.Action.PATCH, key, "/ground/base/minecraft:badlands", cover, null);
        test.assertTrue(resolver.apply(origin, "test:cover", List.of(patch)), "Cover edit composes with layers");

        int number = 0;
        for (String invalid : new String[]{"{layers:[]}", "{layers:[{block:'minecraft:stone',thickness:0}]}",
            "{layers:[{block:'minecraft:stone',thickness:1.5}]}", "{layers:[{block:'missing:rock',thickness:2}]}",
            "{strength:-1}", "{scale:0}", "{unknown:1}"}) {
            test.assertTrue(!resolver.apply(origin, "test:invalid_" + number++, List.of(new DefinitionEdit(
                    DefinitionEdit.Action.PATCH, key, path, JsonParser.parseString(invalid), null))),
                "Invalid strata rolls back");
        }

        var result = adapter.resolve(resolver.freeze().definitions()).tuning();
        var ground = result.surface().ground();
        var base = ground.base("minecraft:badlands");
        var beds = ground.features().get("minecraft:badlands").strata().beds();
        test.assertTrue(beds.length == 5 && beds[0].is(Blocks.CALCITE) && beds[1].is(Blocks.CALCITE)
            && beds[2].is(Blocks.TUFF) && beds[4].is(Blocks.TUFF), "Layer order and widths preserved");
        test.assertTrue(base.top().equals("minecraft:sand") && base.filler().equals("minecraft:sandstone"),
            "Cover roles preserved");

        for (String other : List.of("minecraft:eroded_badlands", "minecraft:wooded_badlands")) {
            var original = baseline.surface().ground();
            test.assertTrue(ground.features().get(other).equals(original.features().get(other))
                && ground.base(other).equals(original.base(other)), "Independent strata and cover for " + other);
        }

        test.assertTrue(result.surface().oceanMaterials().equals(baseline.surface().oceanMaterials()),
            "Ocean materials unchanged");
        test.succeed();
    }

    @GameTest
    public void badlandsStrataPainting(GameTestHelper test) throws IOException {

        var tuning = BaselineGenerationTest.approvedSettings();
        var ground = tuning.surface().ground();
        String id = "minecraft:badlands";
        var features = ground.features().get(id);
        var defaults = features.strata();
        var bands = defaults.beds();

        for (String name : List.of(id, "minecraft:eroded_badlands", "minecraft:wooded_badlands")) {
            var settings = ground.features().get(name);
            test.assertTrue(settings.treatment().mode() == TerrestrialSurface.Mode.REPLACE
                    && settings.cover().enabled() && settings.strata().enabled()
                    && settings.strata().layers().equals(defaults.layers()),
                "Shared terrestrial rules and matching beds for " + name);
            test.assertTrue(settings.strata().heights().contains(63, 63)
                && !settings.strata().heights().contains(62, 63), "Strata start at sea level");
        }

        test.assertTrue(defaults.layers().size() == 17 && bands.length == 62, "Original 17 beds and 62-block repeat retained");
        test.assertTrue(bands[0].is(Blocks.TERRACOTTA) && bands[6].is(Blocks.TERRACOTTA)
            && bands[7].is(BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:orange_terracotta"))) && bands[61].is(BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:brown_terracotta"))), "Original layer boundaries retained");
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.BADLANDS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var noise = random.getOrCreateNoise(Noises.SURFACE);
        var custom = new BiomeSurfaceSettings.Strata(true,
            List.of(new BiomeSurfaceSettings.Layer("minecraft:gold_block", 3)), 0, 4, defaults.heights());
        for (int pass = 0; pass < 3; pass++) {
            var chunk = fixture(test, new ChunkPos(0, 0));
            var strata = pass == 0 ? defaults : custom;
            var cover = new BiomeSurfaceSettings.Cover(true, pass == 2 ? 90 : 0, 0, defaults.heights(), true);
            var base = new SurfaceBook.Base("minecraft:sand", "minecraft:sandstone", 2);
            var settings = new BiomeSurfaceRule.Settings(Map.of(id, features.cover(cover).strata(strata)),
                Map.of(id, base));
            var rule = new BiomeSurfaceRule(63, settings, SurfaceRules.state(Blocks.STONE.defaultBlockState()));
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
            for (int x = 2; x < 14; x++) {
                for (int z = 2; z < 14; z++) {
                    int top = 180 + x;
                    var actual = chunk.getBlockState(new BlockPos(x, top, z));
                    if (pass == 0) {
                        int offset = (int) Math.round(3 * noise.getValue(x * .22, 0, z * .22));
                        test.assertTrue(actual.equals(bands[Math.floorMod(top + offset, bands.length)]), "Default native strata match original displacement and repeat");
                    }
                    else if (pass == 1) {
                        test.assertTrue(actual.is(Blocks.GOLD_BLOCK), "Custom beds reach native cliff painting");
                    }
                    else {
                        test.assertTrue(actual.is(Blocks.SAND), "Gentle cover uses the authored top");
                        test.assertTrue(chunk.getBlockState(new BlockPos(x, top - 1, z)).is(Blocks.SANDSTONE), "Cover filler reaches native painting");
                    }
                }
            }
        }

        test.succeed();
    }

    @GameTest
    public void oceanMaterialDefinitions(GameTestHelper test) {

        var baseline = GenerationSettings.completePreset();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var key = new DefinitionKey("rtg:surface", "rtg:settings");
        var resolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:ocean");
        test.assertTrue(resolver.apply(origin, "test:top", List.of(new DefinitionEdit(
            DefinitionEdit.Action.REPLACE, key, "/oceanFloor/warm/sand/top", new JsonPrimitive("minecraft:red_sand"), null))), "Ocean top override accepted");
        test.assertTrue(resolver.apply(origin, "test:filler", List.of(new DefinitionEdit(
            DefinitionEdit.Action.PATCH, key, "/oceanFloor/warm/sand", JsonParser.parseString("{filler:'minecraft:red_sandstone',support:'minecraft:red_sandstone'}"), null))), "Independent filler/support override accepted");
        int number = 0;
        for (String invalid : new String[]{"{top:'missing:rock'}", "{support:'minecraft:sand'}", "{top:'minecraft:water'}", "{top:7}", "{unknown:1}"}) {
            test.assertTrue(!resolver.apply(origin, "test:invalid_" + number++, List.of(new DefinitionEdit(
                DefinitionEdit.Action.PATCH, key, "/oceanFloor/warm/sand", JsonParser.parseString(invalid), null))), "Invalid ocean material rolls back");
        }

        var result = adapter.resolve(resolver.freeze().definitions()).tuning();
        var materials = result.surface().oceanMaterials();
        test.assertTrue(materials.warm().sand().top().equals("minecraft:red_sand")
            && materials.warm().sand().filler().equals("minecraft:red_sandstone"), "Named edits compose");
        test.assertTrue(materials.cold().equals(OceanFloorMaterials.defaults().cold()), "Other families unchanged");
        test.assertTrue(result.surface().ground(result.surface().ground()).oceanMaterials().equals(materials), "Workbench ground edits preserve ocean overrides");
        test.assertTrue(OceanSurfaceRule.select("warm", 1, 1) == 0
            && OceanSurfaceRule.select("lukewarm", .25, 1) == 0
            && OceanSurfaceRule.select("lukewarm", .251, 1) == 1
            && OceanSurfaceRule.select("cold", -.55, 1) == 1
            && OceanSurfaceRule.select("cold", -.551, 1) == 0
            && OceanSurfaceRule.select("temperate", -.181, 1) == 0
            && OceanSurfaceRule.select("temperate", .421, .101) == 2
            && OceanSurfaceRule.select("temperate", .42, .1) == 1, "Original sediment boundaries retained");
        test.succeed();
    }

    @GameTest
    public void oceanMaterialPainting(GameTestHelper test) throws IOException {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.WARM_OCEAN);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        for (boolean custom : new boolean[]{false, true}) {
            var chunk = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, test.getLevel(),
                PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
            var pos = new BlockPos.MutableBlockPos();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 20; y <= 63; y++) {
                        if (y <= 30) {
                            chunk.setBlockState(pos.set(x, y, z), Blocks.STONE.defaultBlockState());
                        }
                        else if (x != 0) {
                            chunk.setBlockState(pos.set(x, y, z), Blocks.WATER.defaultBlockState());
                        }
                    }
                }
            }

            chunk.setBlockState(new BlockPos(2, 29, 2), Blocks.AIR.defaultBlockState());
            Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
            var palette = OceanFloorMaterials.Palette.defaults();
            if (custom) {
                palette = new OceanFloorMaterials.Palette(
                    new OceanFloorMaterials.Material("minecraft:red_sand", "minecraft:red_sandstone", "minecraft:gold_block"), null, null);
            }

            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null,
                new OceanSurfaceRule("warm", false, 63, palette), Set.of(biome));
            test.assertTrue(chunk.getBlockState(new BlockPos(1, 30, 1)).is(custom ? Blocks.RED_SAND : Blocks.SAND), "Ocean top role paints the floor");
            test.assertTrue(chunk.getBlockState(new BlockPos(1, 29, 1)).is(custom ? Blocks.RED_SANDSTONE : Blocks.SANDSTONE), "Filler role paints below the floor");
            test.assertTrue(chunk.getBlockState(new BlockPos(2, 30, 2)).is(custom ? Blocks.GOLD_BLOCK : Blocks.SANDSTONE), "Unsupported falling top uses solid support");
            test.assertTrue(chunk.getBlockState(new BlockPos(0, 30, 1)).is(Blocks.STONE), "Dry columns stay untouched");
            test.assertTrue(chunk.getBlockState(new BlockPos(1, 27, 1)).is(Blocks.STONE)
                && chunk.getBlockState(new BlockPos(1, 31, 1)).is(Blocks.WATER), "Depth and water remain unchanged");
        }

        test.succeed();
    }

    @GameTest
    public void undergroundSurfaceDefinitions(GameTestHelper test) {

        var baseline = GenerationSettings.completePreset();
        var authored = baseline.world().undergroundRivers().withEnabled(false).withBlock(0, "minecraft:granite")
            .withLighting(.4, 4, 6, 12);
        baseline = baseline.withWorld(baseline.world().withUndergroundRivers(authored));
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var documents = adapter.documents();
        var key = new DefinitionKey("rtg:surface", "rtg:settings");
        var json = new Gson();
        test.assertTrue(json.toJsonTree(baseline).equals(json.toJsonTree(adapter.resolve(new DefinitionSnapshot(documents)).tuning())), "Exposed palette preserves complete authored settings");
        var resolver = new DefinitionResolver(documents, List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:underground");
        test.assertTrue(resolver.apply(origin, "test:base", List.of(new DefinitionEdit(
            DefinitionEdit.Action.REPLACE, key, "/undergroundRivers/palette/base", new JsonPrimitive("minecraft:deepslate"), null))), "Named base edit accepted");
        test.assertTrue(resolver.apply(origin, "test:patch", List.of(new DefinitionEdit(
            DefinitionEdit.Action.PATCH, key, "/undergroundRivers/palette", JsonParser.parseString("{firstPatch:'minecraft:calcite'}"), null))), "Independent patch edit accepted");
        int number = 0;
        for (String invalid : new String[]{"{palette:{base:'missing:rock'}}", "{palette:{base:7}}", "{palette:{base:''}}", "{enabled:true}", "{palette:{unknown:'minecraft:stone'}}"}) {
            test.assertTrue(!resolver.apply(origin, "test:bad_" + number++, List.of(new DefinitionEdit(
                DefinitionEdit.Action.PATCH, key, "/undergroundRivers", JsonParser.parseString(invalid), null))), "Invalid palette or world-control edit rejected");
        }

        var resolved = adapter.resolve(resolver.freeze().definitions()).tuning();
        var expected = baseline.withWorld(baseline.world().withUndergroundRivers(
            authored.withBlock(0, "minecraft:deepslate").withBlock(1, "minecraft:calcite")));
        test.assertTrue(json.toJsonTree(resolved).equals(json.toJsonTree(expected)), "Only requested palette roles change; world and lighting settings remain intact");
        documents.get(key).remove("undergroundRivers");
        test.assertTrue(adapter.resolve(new DefinitionSnapshot(documents)).tuning().world().undergroundRivers().equals(authored), "Older surface documents inherit the authored palette");
        test.succeed();
    }

    @GameTest
    public void coastalSurfaceDefinitions(GameTestHelper test) {

        var json = new Gson();
        var baseline = GenerationSettings.completePreset();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var terrain = new DefinitionKey("rtg:terrain", "rtg:settings");
        var surface = new DefinitionKey("rtg:surface", "rtg:settings");
        var documents = adapter.documents();
        test.assertTrue(!documents.get(terrain).getAsJsonObject("coast").has("palettes"), "Palettes leave terrain definitions");
        test.assertTrue(json.toJsonTree(adapter.resolve(new DefinitionSnapshot(documents)).tuning()).equals(json.toJsonTree(baseline)), "Coastal relocation preserves exact saved settings");
        var resolver = new DefinitionResolver(documents, List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:coast");
        test.assertTrue(resolver.apply(origin, "test:legacy", List.of(
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, terrain, "/coast/cliffs/surfaces", new JsonPrimitive("BIOME"), null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, surface, "/coastalCliffs/surfaces", new JsonPrimitive("STYLED"), null))), "Legacy and canonical edits compose in order");
        var palettes = documents.get(surface).getAsJsonObject("coastalCliffs").getAsJsonObject("palettes").deepCopy();
        palettes.getAsJsonObject("pale").getAsJsonArray("layers").get(0).getAsJsonObject().addProperty("block", "minecraft:diamond_block");
        test.assertTrue(resolver.apply(origin, "test:legacy_palette", List.of(
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, terrain, "/coast/palettes", palettes, null))), "Legacy palette replacement accepted");
        test.assertTrue(!resolver.apply(origin, "test:invalid", List.of(
            new DefinitionEdit(DefinitionEdit.Action.PATCH, surface, "/coastalCliffs", JsonParser.parseString("{unknown:1}"), null))), "Unknown coastal controls rejected");
        var result = adapter.resolve(resolver.freeze().definitions()).tuning();
        test.assertTrue(result.coast().cliffs().equals(baseline.coast().cliffs()), "Palette edits preserve cliff geometry and mode");
        test.assertTrue(result.coast().palettes().pale().layers().get(0).block().equals("minecraft:diamond_block"), "Legacy palette preserved after rollback");
        test.succeed();
    }

    @GameTest
    public void terrestrialRockDefinitions(GameTestHelper test) throws IOException {

        var baseline = BaselineGenerationTest.approvedSettings();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var key = new DefinitionKey("rtg:surface", "rtg:settings");
        var surface = adapter.documents().get(key);
        test.assertTrue(!surface.has("rocks") && !surface.has("mountain"), "Only terrestrial rock controls");
        var resolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:rock");
        String path = "/ground/features/minecraft:stony_peaks/treatment/rock";
        var edit = new DefinitionEdit(DefinitionEdit.Action.PATCH, key, path,
            JsonParser.parseString("{depth:4,dark:{'minecraft:stone':'minecraft:basalt'}}"), null);
        test.assertTrue(resolver.apply(origin, "test:palette", List.of(edit)), "Terrestrial rock patch accepted");
        int index = 0;
        for (String invalid : List.of("{depth:0}", "{base:'missing:rock'}",
            "{dark:{'missing:rock':'minecraft:basalt'}}", "{dark:{'minecraft:stone':'missing:rock'}}")) {
            var change = new DefinitionEdit(DefinitionEdit.Action.PATCH, key, path, JsonParser.parseString(invalid), null);
            test.assertTrue(!resolver.apply(origin, "test:invalid_" + index++, List.of(change)),
                "Invalid rock patch rolls back");
        }

        var result = adapter.resolve(resolver.freeze().definitions()).tuning().surface().ground();
        var peaks = result.features("minecraft:stony_peaks").treatment();
        test.assertTrue(peaks.rock().depth() == 4 && peaks.rock().dark().get("minecraft:stone").equals("minecraft:basalt"),
            "Rock depth and regional material are independent of rejected edits");
        var before = baseline.surface().ground();
        test.assertTrue(peaks.snow().equals(before.features("minecraft:stony_peaks").treatment().snow())
                && result.features("minecraft:jagged_peaks").equals(before.features("minecraft:jagged_peaks")),
            "Rock edits preserve snow and other biomes");
        test.succeed();
    }

    @GameTest
    public void regionalRockAndSnow(GameTestHelper test) throws IOException {

        var tuning = BaselineGenerationTest.approvedSettings();
        var registry = test.getLevel().registryAccess();
        var compiled = TerrainCompilation.compile(registry, tuning);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var styles = random.getOrCreateNoise(CoastalCliffStyle.NOISE);
        var biome = registry.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.STONY_PEAKS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        String id = "minecraft:stony_peaks";
        var rock = new TerrestrialSurface.Rock(true, "minecraft:andesite", 5, List.of(),
            Map.of("minecraft:andesite", "minecraft:basalt"));
        var line = new SnowLineSettings(true, 100, 100, -.45, .15, 85, 0, 2);
        var snow = new TerrestrialSurface.Snow(true, false, 300, line, 0, 32, 1, 32, 8, .2, null);
        var treatment = new TerrestrialSurface(TerrestrialSurface.Mode.REPLACE, rock, snow, false);
        var features = new BiomeSurfaceSettings(null, null, treatment);
        var base = new SurfaceBook.Base("minecraft:stone", "", 0);
        var settings = new BiomeSurfaceRule.Settings(Map.of(id, features), Map.of(id, base));
        var rule = new BiomeSurfaceRule(63, settings, SurfaceRules.state(Blocks.STONE.defaultBlockState()));
        boolean normal = false;
        boolean dark = false;
        for (int i = 0; i < 128 && !(normal && dark); i++) {
            var location = new ChunkPos(i * 17, i * 11);
            int x = location.getMinBlockX() + 8;
            int z = location.getMinBlockZ() + 8;
            double selection = styles.getValue(x, 0, z);
            if (RockRegionSelector.transition(selection)) {
                continue;
            }

            boolean useDark = selection <= -.15;
            if (useDark ? dark : normal) {
                continue;
            }

            var chunk = fixture(test, location);
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
            var top = new BlockPos(x, 188, z);
            test.assertTrue(chunk.getBlockState(top).is(Blocks.SNOW_BLOCK)
                && chunk.getBlockState(top.below()).is(Blocks.SNOW_BLOCK), "Climate snow covers both palettes");
            var expected = useDark ? Blocks.BASALT : Blocks.ANDESITE;
            test.assertTrue(chunk.getBlockState(top.below(2)).is(expected)
                && chunk.getBlockState(top.below(4)).is(expected)
                && chunk.getBlockState(top.below(5)).is(Blocks.STONE), "Regional material respects rock depth");
            dark |= useDark;
            normal |= !useDark;
        }

        test.assertTrue(normal && dark, "Both rock regions exercised");
        test.succeed();
    }

    private static ProtoChunk fixture(GameTestHelper test, ChunkPos location) {

        var chunk = new ProtoChunk(location, UpgradeData.EMPTY, test.getLevel(),
            PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
        var position = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 160; y <= 180 + x; y++) {
                    chunk.setBlockState(position.set(location.getMinBlockX() + x, y, z),
                        Blocks.STONE.defaultBlockState());
                }
            }
        }

        Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    private record FixedBiomes(Holder<Biome> biome) implements BiomeManager.NoiseBiomeSource {

        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return biome;
        }
    }

    @GameTest
    public void seededRegionsAndBoundaryContinuity(GameTestHelper test) throws IOException {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        for (long seed : new long[]{4229393607241102979L, 1234567L, -7654321L}) {
            var random = RandomState.create(compiled.settings(), compiled.noises(), seed);
            var styles = random.getOrCreateNoise(CoastalCliffStyle.NOISE);
            var noise = random.getOrCreateNoise(Noises.SURFACE);
            int[] counts = new int[2];
            int transitions = 0;
            long start = System.nanoTime();
            for (int z = -4096; z < 4096; z += 16) {
                for (int x = -4096; x < 4096; x += 16) {
                    double selection = styles.getValue(x, 0, z);
                    counts[RockRegionSelector.family(selection, 0).ordinal()]++;
                    if (RockRegionSelector.transition(selection)) {
                        transitions++;
                    }
                }
            }

            System.out.println(
                "REGIONAL ROCK seed=" + seed + " normal=" + counts[0] + " dark=" + counts[1] + " boundary=" + transitions + " selectionMs="
                    + (System.nanoTime() - start) / 1_000_000.0);
            for (int count : counts) {
                test.assertTrue(count > 1000, "All rock families occur across the sampled region");
            }

            var reused = new CoastalCliffStyle.PatchColumn();
            for (int x : new int[]{-17, -16, -1, 0, 15, 16, 31, 32}) {
                for (int y = 240; y >= 100; y--) {
                    double patch = reused.sample(noise, x, y, 15);
                    double fresh = new CoastalCliffStyle.PatchColumn().sample(noise, x, y, 15);
                    test.assertTrue(patch == fresh, "Boundary noise is independent of column cache history");
                    for (double edge : new double[]{-.15}) {
                        test.assertTrue(RockRegionSelector.family(edge, patch)
                            == RockRegionSelector.family(edge, fresh), "Boundary palette is traversal-independent");
                    }
                }
            }
        }

        test.succeed();
    }
}
