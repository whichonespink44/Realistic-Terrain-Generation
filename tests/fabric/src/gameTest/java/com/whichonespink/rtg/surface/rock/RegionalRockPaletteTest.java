package com.whichonespink.rtg.surface.rock;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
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
import net.minecraft.world.level.block.state.BlockState;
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
                    && settings.strata().layers().equals(defaults.layers())
                    && !tuning.surface().rocks().containsKey(name),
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
    public void namedRockControls(GameTestHelper test) {

        var json = new Gson();
        var baseline = GenerationSettings.completePreset();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var key = new DefinitionKey("rtg:surface", "rtg:settings");
        var documents = adapter.documents();
        var named = documents.get(key).getAsJsonObject("mountain").getAsJsonObject("values");
        test.assertTrue(named.size() == RockSurfaceSettings.COUNT, "Every saved control has a definition name");
        var resolved = adapter.resolve(new DefinitionSnapshot(documents)).tuning();
        test.assertTrue(json.toJsonTree(baseline).equals(json.toJsonTree(resolved)),
            "Named definition round trip preserves all generation settings exactly");
        var resolver = new DefinitionResolver(documents, List.of(adapter));
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:rocks");
        test.assertTrue(resolver.apply(origin, "test:slope", List.of(new DefinitionEdit(
                DefinitionEdit.Action.REPLACE, key, "/mountain/values/minimum_slope", new JsonPrimitive(40), null))),
            "Named scalar replacement accepted");
        test.assertTrue(resolver.apply(origin, "test:depth", List.of(new DefinitionEdit(
                DefinitionEdit.Action.PATCH, key, "/mountain/values", JsonParser.parseString("{paint_depth:4}"), null))),
            "Independent control patch accepted");
        var legacy = json.toJsonTree(baseline.mountain().with(11, 35).values());
        test.assertTrue(resolver.apply(origin, "test:legacy_then_named", List.of(
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, key, "/mountain/values", legacy, null),
            new DefinitionEdit(DefinitionEdit.Action.REPLACE, key, "/mountain/values/paint_depth",
                new JsonPrimitive(3), null))), "Legacy array is canonicalized before the next edit");
        test.assertTrue(resolver.apply(origin, "test:independent", List.of(new DefinitionEdit(
                DefinitionEdit.Action.REPLACE, key, "/mountain/values/cover_bias", new JsonPrimitive(.8), null))),
            "Later transaction preserves other controls");
        for (String invalid : new String[]{"{minimum_slope:100}", "{minimum_slope:'40'}", "{minumum_slope:40}"}) {
            test.assertTrue(!resolver.apply(origin, "test:invalid_" + Math.abs(invalid.hashCode()), List.of(
                new DefinitionEdit(DefinitionEdit.Action.PATCH, key, "/mountain/values",
                    JsonParser.parseString(invalid), null))), "Invalid control transaction rejected");
        }

        var result = resolver.freeze();
        var mountain = adapter.resolve(result.definitions()).tuning().mountain();
        test.assertTrue(mountain.minimumSlopeDegrees() == 35 && mountain.paintDepth() == 3
            && mountain.coverBias() == .8, "Independent edits and rollback preserve accepted controls");
        test.assertTrue(result.definitions().document(key).getAsJsonObject("mountain").get("values").isJsonObject(),
            "Legacy arrays do not leak into the resolved definition snapshot");
        for (int size : new int[]{9, 11, 14, 20, 29, 31, 35}) {
            var old = new JsonObject();
            old.add("values", json.toJsonTree(baseline.mountain().values().subList(0, size)));
            var restored = adapter.documents();
            restored.get(key).getAsJsonObject("rocks").add("minecraft:plains", old);
            var normalized = new DefinitionResolver(restored, List.of(adapter)).freeze();
            var expected = json.fromJson(old, RockSurfaceSettings.class);
            test.assertTrue(adapter.resolve(normalized.definitions()).tuning().surface().rocks()
                .get("minecraft:plains").equals(expected), "Legacy control lengths retain their defaults");
        }

        test.succeed();
    }

    @GameTest
    public void nativeSurfacePaletteOnly(GameTestHelper test) throws IOException {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var styles = random.getOrCreateNoise(CoastalCliffStyle.NOISE);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.STONY_PEAKS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ordinary = RockSurfaceSettings.defaults().with(14, 2).with(18, 0);
        var identical = new RegionalRockPalettes(true, ordinary.materials().subList(0, 8));
        var markers = new RegionalRockPalettes(true, Collections.nCopies(8, "minecraft:diamond_block"));
        boolean[] seen = new boolean[2];
        int fixtures = 0;
        for (int coordinate = -4096; coordinate <= 4096; coordinate += 128) {
            var family = RegionalRockPalettes.family(styles.getValue(coordinate, 0, 0), 0);
            if (seen[family.ordinal()]) {
                continue;
            }

            seen[family.ordinal()] = true;
            for (int adjacent = 0; adjacent < 2; adjacent++) {
                var location = new ChunkPos((coordinate >> 4) + adjacent, 0);
                var baseline = fixture(test, location);
                var same = fixture(test, location);
                var marked = fixture(test, location);
                random.surfaceSystem().buildSurface(random, manager, false, context, baseline, null,
                    new RockSurfaceRule(ordinary), Set.of(biome));
                random.surfaceSystem().buildSurface(random, manager, false, context, same, null,
                    new RockSurfaceRule(ordinary.withRegional(identical)), Set.of(biome));
                random.surfaceSystem().buildSurface(random, manager, false, context, marked, null,
                    new RockSurfaceRule(ordinary.withRegional(markers)), Set.of(biome));
                for (int x = location.getMinBlockX(); x <= location.getMaxBlockX(); x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = 160; y < 197; y++) {
                            var position = new BlockPos(x, y, z);
                            var original = baseline.getBlockState(position);
                            test.assertTrue(original.equals(same.getBlockState(position)),
                                "Identical palettes preserve the exact surface through the native painter");
                            var actual = marked.getBlockState(position);
                            if (original.isAir()) {
                                test.assertTrue(actual.isAir(), "Regional painting never changes the mountain shape");
                                continue;
                            }

                            double selection = styles.getValue(x, 0, z);
                            double patch = 0;
                            if (RegionalRockPalettes.transition(selection)) {
                                patch = new CoastalCliffStyle.PatchColumn().sample(
                                    random.getOrCreateNoise(Noises.SURFACE), x, y, z);
                            }

                            var expected = switch (RegionalRockPalettes.family(selection, patch)) {
                                case NORMAL -> original;
                                case DARK -> Blocks.DIAMOND_BLOCK.defaultBlockState();
                            };
                            test.assertTrue(actual.equals(expected),
                                "Native painter resolves the expected regional rock");
                        }
                    }
                }

                fixtures++;
            }
        }

        test.assertTrue(fixtures == 4, "Native surface coverage includes both families and adjacent chunks");
        test.succeed();
    }

    @GameTest
    public void climateSnowSkin(GameTestHelper test) throws IOException {

        var snow = MountainSnowCover.defaults();
        test.assertTrue(snow.covers(220, .2, -.45, 0), "Cold upper shoulders hold snow");
        test.assertTrue(!snow.covers(220, .2, .15, 0), "Warm shoulders remain rocky");
        test.assertTrue(!snow.covers(310, 2, -.45, 0), "Steep faces remain bare");
        test.assertTrue(!snow.covers(170, 0, -.45, -1), "Low ground stays bare");
        var ordinary = RockSurfaceSettings.defaults().with(14, 2).with(18, 0);
        var cover = new MountainSnowCover(true, 160, 170, -.45, .15, 60, 0, 3);
        var snowy = ordinary.withSnowCover(cover);
        var json = new Gson();
        test.assertTrue(snowy.equals(json.fromJson(json.toJson(snowy), RockSurfaceSettings.class)),
            "Snow settings survive serialization");
        test.assertTrue(snowy.with(7, 100).material(0, "minecraft:stone").ground(List.of("minecraft:stone"))
                .shadowOnly(true).enabled(false).withRegional(RegionalRockPalettes.defaults()).snowCover().equals(cover),
            "Ordinary edits preserve snow settings");
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.STONY_PEAKS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var location = new ChunkPos(0, 0);
        var baseline = fixture(test, location);
        var actual = fixture(test, location);
        random.surfaceSystem().buildSurface(random, manager, false, context, baseline, null,
            new RockSurfaceRule(ordinary), Set.of(biome));
        random.surfaceSystem().buildSurface(random, manager, false, context, actual, null,
            new RockSurfaceRule(snowy), Set.of(biome));
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 160; y <= 197; y++) {
                    var position = new BlockPos(x, y, z);
                    var expected = baseline.getBlockState(position);
                    if (y <= 180 + x && y > 177 + x) {
                        expected = Blocks.SNOW_BLOCK.defaultBlockState();
                    }

                    test.assertTrue(actual.getBlockState(position).equals(expected),
                        "Native snow skin preserves air and all rock below its depth");
                }
            }
        }

        var settings = GenerationSettings.completePreset();
        var adapter = new AuthoringDefinitions(settings, test.getLevel().registryAccess());
        var documents = adapter.documents();
        documents.get(new DefinitionKey("rtg:surface", "rtg:settings")).getAsJsonObject("rocks")
            .add("minecraft:stony_peaks", json.toJsonTree(snowy));
        test.assertTrue(adapter.resolve(new DefinitionSnapshot(documents)).tuning().surface().rocks()
            .get("minecraft:stony_peaks").snowCover().equals(cover), "Snow cover resolves through surface definitions");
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
    public void settingsAndDefinitionIsolation(GameTestHelper test) {

        var json = new Gson();
        var ordinary = RockSurfaceSettings.defaults().with(14, 2);
        var palettes = RegionalRockPalettes.defaults().enabled(true);
        var regional = ordinary.withRegional(palettes);
        test.assertTrue(!ordinary.regionalEnabled() && regional.regionalEnabled(), "Existing settings stay opt-out");
        test.assertTrue(regional.equals(json.fromJson(json.toJson(regional), RockSurfaceSettings.class)),
            "Regional palettes survive settings serialization");
        test.assertTrue(regional.with(7, 100).material(0, "minecraft:stone").ground(List.of("minecraft:stone"))
            .shadowOnly(true).enabled(false).regional().equals(palettes), "Ordinary edits retain regional settings");
        var normal = new BlockState[10];
        for (int slot = 0; slot < normal.length; slot++) {
            normal[slot] = BuiltInRegistries.BLOCK.getValue(
                Identifier.parse(ordinary.material(slot))).defaultBlockState();
        }

        var resolved = palettes.resolve(normal);
        test.assertTrue(resolved[0] == normal, "Normal palette preserves exact authored states");
        for (var states : resolved) {
            test.assertTrue(states[8] == normal[8] && states[9] == normal[9], "Cover roles remain unchanged");
        }

        test.assertTrue(palettes.material(RegionalRockPalettes.Family.DARK, 0, "missing:rock").resolve(normal)[1][0]
            == normal[0], "Missing optional material falls back to the authored normal role");
        var original = JsonParser.parseString(
            "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}");
        var restored = json.fromJson(json.toJson(ordinary), RockSurfaceSettings.class);
        test.assertTrue(RockSurfaceRules.apply(original, Map.of("minecraft:plains", ordinary)).equals(
            RockSurfaceRules.apply(original, Map.of("minecraft:plains", restored))), "Legacy rule serialization is stable");
        var baseline = GenerationSettings.completePreset();
        var adapter = new AuthoringDefinitions(baseline, test.getLevel().registryAccess());
        var documents = adapter.documents();
        var surface = documents.get(new DefinitionKey("rtg:surface", "rtg:settings"));
        surface.getAsJsonObject("rocks").add("minecraft:stony_peaks", json.toJsonTree(regional));
        surface.getAsJsonObject("rocks").getAsJsonObject("minecraft:stony_peaks")
            .getAsJsonObject("regional").add("warm", json.toJsonTree(palettes.dark()));
        var result = adapter.resolve(new DefinitionSnapshot(documents)).tuning();
        test.assertTrue(result.surface().rocks().get("minecraft:stony_peaks").regionalEnabled(),
            "Surface definitions resolve regional shading");
        test.assertTrue(!json.toJsonTree(result.surface().rocks().get("minecraft:stony_peaks").regional())
            .getAsJsonObject().has("warm"), "Retired warm data is ignored and not exported again");
        test.assertTrue(RegionalRockPalettes.family(0, 0) == RegionalRockPalettes.Family.NORMAL,
            "Former warm regions now use normal rock");
        test.assertTrue(result.mountain().equals(baseline.mountain()), "Global shading is untouched");
        for (var entry : baseline.surface().rocks().entrySet()) {
            if (!entry.getKey().equals("minecraft:stony_peaks")) {
                test.assertTrue(entry.getValue().equals(result.surface().rocks().get(entry.getKey())),
                    "Other biome shading is untouched");
            }
        }

        surface.getAsJsonObject("rocks").add("minecraft:stony_peaks", json.toJsonTree(regional.withRegional(
            palettes.material(RegionalRockPalettes.Family.DARK, 0, "missing:rock"))));
        boolean rejected = false;
        try {
            adapter.resolve(new DefinitionSnapshot(documents));
        }
        catch (IllegalArgumentException expected) {
            rejected = true;
        }

        test.assertTrue(rejected, "New data-pack material references are validated");
        test.succeed();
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
                    counts[RegionalRockPalettes.family(selection, 0).ordinal()]++;
                    if (RegionalRockPalettes.transition(selection)) {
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
                        test.assertTrue(RegionalRockPalettes.family(edge, patch)
                            == RegionalRockPalettes.family(edge, fresh), "Boundary palette is traversal-independent");
                    }
                }
            }
        }

        test.succeed();
    }
}
