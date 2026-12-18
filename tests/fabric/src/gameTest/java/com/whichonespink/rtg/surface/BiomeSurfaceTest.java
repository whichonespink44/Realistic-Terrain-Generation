package com.whichonespink.rtg.surface;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.BaselineGenerationTest;
import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.compat.terrablender.TerraBlenderSurfaces;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.DefinitionSnapshot;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Cover;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Heights;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Layer;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Strata;
import com.whichonespink.rtg.surface.TerrainConditions.Condition;
import com.whichonespink.rtg.surface.TerrainConditions.Direction;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrainConditions.Preference;
import com.whichonespink.rtg.surface.TerrainConditions.Signal;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Options;
import com.whichonespink.rtg.surface.TerrestrialSurface.Rock;
import com.whichonespink.rtg.surface.TerrestrialSurface.Snow;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;
import com.whichonespink.rtg.surface.SnowLineSettings;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Tests cover and beds through the native surface walk, using controlled hillsides.
 */
public final class BiomeSurfaceTest {

    @GameTest
    public void surfaceMixCompilation(GameTestHelper test) throws Exception {

        var settings = BaselineGenerationTest.approvedSettings();
        var adapter = new AuthoringDefinitions(settings, test.getLevel().registryAccess());
        var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:mixes");
        var surface = new DefinitionKey("rtg:surface", "rtg:settings");
        var resolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
        var baseline = adapter.resolve(new DefinitionSnapshot(adapter.documents())).compilation();

        var forestMix = settings.surface().ground().rules("minecraft:forest").getFirst().block("minecraft:moss_block");
        var forest = new DefinitionEdit(DefinitionEdit.Action.REPLACE, surface, "/ground/biomes/minecraft:forest",
            RecipeBook.GSON.toJsonTree(List.of(forestMix)), null);
        test.assertTrue(resolver.apply(origin, "test:forest", List.of(forest)), "Runtime mix accepted");
        var runtime = adapter.resolve(resolver.freeze().definitions());
        test.assertTrue(runtime.compilation() == baseline, "Later painting reuses the compiled surface");

        String id = "minecraft:windswept_hills";
        var mixes = RecipeBook.GSON.toJsonTree(settings.surface().ground().rules(id)).getAsJsonArray();
        var dirt = mixes.get(mixes.size() - 1).getAsJsonObject();
        test.assertTrue(dirt.get("block").getAsString().equals("minecraft:coarse_dirt"), "Highlands dirt fixture");
        dirt.addProperty("block", "minecraft:moss_block");
        var edit = new DefinitionEdit(DefinitionEdit.Action.REPLACE, surface, "/ground/biomes/" + id, mixes, null);
        var layers = new DefinitionResolver(adapter.documents(), List.of(adapter));
        test.assertTrue(layers.apply(origin, "test:highlands", List.of(edit)), "Highlands mix accepted");
        var snapshot = layers.freeze().definitions();
        var updated = adapter.resolve(snapshot);
        var expected = updated.tuning().surface().ground().rules(id);
        test.assertTrue(expected.getLast().block().equals("minecraft:moss_block"), "Resolved mix contains moss");
        var compiled = updated.compilation();
        var ops = RegistryOps.create(JsonOps.INSTANCE, compiled.provider());
        var rule = SurfaceRules.RuleSource.CODEC.encodeStart(ops, compiled.settings().surfaceRule()).getOrThrow();
        test.assertTrue(containsMixes(rule.getAsJsonObject(), id, RecipeBook.GSON.toJsonTree(expected)),
            "Compiled Replace surface must contain the resolved Highlands mixes");
        test.assertTrue(compiled != baseline, "A Replace mix edit invalidates the compiled surface");
        test.assertTrue(adapter.resolve(snapshot).compilation() == compiled, "Repeated resolution reuses the edit");
        test.succeed();
    }

    private static boolean containsMixes(JsonObject rule, String biome, JsonElement expected) {

        if (rule.has("settings") && rule.getAsJsonObject("settings").has("mixes")) {
            var mixes = rule.getAsJsonObject("settings").getAsJsonObject("mixes");
            return expected.equals(mixes.get(biome));
        }

        if (rule.has("sequence")) {
            for (var child : rule.getAsJsonArray("sequence")) {
                if (containsMixes(child.getAsJsonObject(), biome, expected)) {
                    return true;
                }
            }
        }

        return false;
    }

    @GameTest
    public void terrainMixes(GameTestHelper test) {

        var zero = DensityFunctions.constant(0);
        var sampler = new Climate.Sampler(zero, zero, zero, zero, zero, zero, List.of());
        var terrain = new SurfaceTerrain(fixture(test, 1), Heightmap.Types.OCEAN_FLOOR_WG, sampler);
        var higher = new Preference(Direction.HIGHER, 17, 27, null, null, 3);
        var lower = new Preference(Direction.LOWER, 45, 0, null, null, 1);
        var band = new Preference(Direction.RANGE, 10, 20, 30.0, 40.0, 1);
        test.assertTrue(band.score(10) == 0 && band.score(15) == .5 && band.score(20) == 1
            && band.score(30) == 1 && band.score(35) == .5 && band.score(40) == 0, "Range ramps and plateau");

        var limits = new Condition(17.0, 27.0, true, higher);
        var gradient = new Condition(45.0, 45.0, false, lower);
        var rules = Map.of(Signal.ELEVATION, limits, Signal.LOCAL_SLOPE, gradient);
        var settings = new TerrainConditions(Distribution.TERRAIN, rules, .5, .75);
        var original = SurfaceBook.Rule.forest();
        var rule = original.terrain(settings);
        test.assertTrue(settings.suitability(terrain, 5, 8, 63) == .375, "Weighted preferences combine");
        test.assertTrue(!SurfaceRuntime.accepts(rule, terrain, 1, 9, 8, 63)
            && SurfaceRuntime.accepts(rule, terrain, 1, 10, 8, 63)
            && !SurfaceRuntime.accepts(rule, terrain, 1, 11, 8, 63), "Inclusive suitability and hard limits");

        var disabled = new Preference(Direction.HIGHER, 0, 1, null, null, 0);
        var onlyLimits = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.ELEVATION, new Condition(85.0, null, false, disabled)), .5, 1);
        test.assertTrue(!SurfaceRuntime.accepts(rule.terrain(onlyLimits), terrain, 2, 4, 0, 63)
                && SurfaceRuntime.accepts(rule.terrain(onlyLimits), terrain, 2, 5, 0, 63),
            "Zero weight preserves restrictions without requiring a score");

        var legacy = RecipeBook.GSON.toJsonTree(original).getAsJsonObject();
        test.assertTrue(!legacy.has("terrain") && RecipeBook.GSON.fromJson(legacy, SurfaceBook.Rule.class)
            .conditions().equals(TerrainConditions.noise()), "Existing rules keep their noise-only format");
        var edited = rule.with(2, .25).block("minecraft:stone").ground(List.of("minecraft:dirt"))
            .enabled(false).selection(SurfaceBook.Selection.ABOVE);
        var duplicate = edited.duplicate();
        var book = new SurfaceBook(Map.of("minecraft:forest", List.of(original, edited, duplicate)));
        var encoded = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        test.assertTrue(SurfaceBook.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().equals(book)
            && settings.equals(edited.conditions()) && !edited.id().equals(duplicate.id())
            && settings.equals(duplicate.conditions()), "Round trips, sliders and duplication retain terrain inputs");

        var combined = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, Map.of(Signal.ELEVATION, limits), 0, .5);
        for (var selection : SurfaceBook.Selection.values()) {
            var noise = original.selection(selection);
            var mix = noise.terrain(combined);
            for (int x = 0; x < 16; x++) {
                boolean expected = x <= 10 && SurfaceRuntime.matches(noise, SurfaceRuntime.noise(2, noise, x, 0));
                test.assertTrue(SurfaceRuntime.accepts(mix, terrain, 2, x, 0, 63) == expected,
                    "Zero influence keeps the exact patch inside the limits");
            }
        }

        var favourHigh = Map.of(Signal.ELEVATION, new Condition(null, null, true, higher));
        var moderate = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, favourHigh, .5, .5);
        var strong = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, favourHigh, 1, .5);
        for (var selection : SurfaceBook.Selection.values()) {
            var noise = original.selection(selection);
            var middle = noise.terrain(moderate);
            var maximum = noise.terrain(strong);
            int changes = 0;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    boolean a = SurfaceRuntime.accepts(noise, terrain, 2, x, z, 63);
                    boolean b = SurfaceRuntime.accepts(middle, terrain, 2, x, z, 63);
                    boolean c = SurfaceRuntime.accepts(maximum, terrain, 2, x, z, 63);
                    if (x < 5) {
                        test.assertTrue((!c || b) && (!b || a), "Low ground can only lose coverage");
                    }
                    else if (x > 5) {
                        test.assertTrue((!a || b) && (!b || c), "High ground can only gain coverage");
                    }
                    else {
                        test.assertTrue(a == b && b == c, "Neutral ground retains the patch");
                    }

                    if (a != c) {
                        changes++;
                    }
                }
            }

            test.assertTrue(changes > 0, "Influence shifts patch boundaries for " + selection);
        }

        test.succeed();
    }

    @GameTest
    public void materialPalettes(GameTestHelper test) {

        var original = new SurfaceBook.Rule("rtg:test/turf", true, "minecraft:coarse_dirt", List.of(),
            40, 8.8, .13, -1, .47, SurfaceBook.Selection.ABOVE);
        var palette = new SurfacePalette(75, 5, List.of(new SurfacePalette.Entry("minecraft:rooted_dirt", 25)));
        var mix = original.palette(palette);
        var copy = mix.duplicate().with(0, 30).enabled(false).options(Options.defaults(Target.BASE));
        test.assertTrue(copy.palette().equals(palette) && !copy.id().equals(mix.id()), "Copied mix lost its palette");
        test.assertTrue(mix.palette(null).equals(original), "Removing the last alternative restores the original");
        var book = new SurfaceBook(Map.of("minecraft:plains", List.of(mix)));
        var json = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        test.assertTrue(SurfaceBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().equals(book),
            "Material palette failed to round trip");

        int rooted = 0;
        int changes = 0;
        for (int x = -128; x < 128; x++) {
            for (int z = -128; z < 128; z++) {
                String block = mix.material(42, x, z);
                if (!block.equals(original.block())) {
                    rooted++;
                }

                if (!block.equals(mix.material(42, x + 1, z))) {
                    changes++;
                }

                if (SurfaceRuntime.accepts(original, null, 42, x, z, 63)
                    != SurfaceRuntime.accepts(mix, null, 42, x, z, 63)) {
                    throw new AssertionError("Material choice moved a patch boundary");
                }
            }
        }

        test.assertTrue(rooted > 14000 && rooted < 19000, "Unexpected rooted dirt share " + rooted);
        test.assertTrue(changes > 0 && changes < 20000, "Expected coherent material patches");
        test.succeed();
    }

    @GameTest
    public void terrainSettings(GameTestHelper test) {

        var range = new Preference(Direction.RANGE, 15, 25, 40.0, 55.0, 3);
        var slope = new Condition(10.0, null, false, range);
        var river = new Condition(null, null, false, new Preference(Direction.HIGHER, 0, 1, null, null, 1));
        var settings = new TerrainConditions(Distribution.NOISE_AND_TERRAIN,
            Map.of(Signal.LOCAL_SLOPE, slope, Signal.RIVER_INFLUENCE, river, Signal.VALLEY_INFLUENCE, river,
                Signal.LAKE_INFLUENCE, river, Signal.ENCLOSURE, new Condition(-4.0, 12.0, false, null)),
            0, .5);
        var json = RecipeBook.GSON.toJsonTree(settings);
        test.assertTrue(settings.equals(RecipeBook.GSON.fromJson(json, TerrainConditions.class)),
            "Terrain conditions survive a settings round trip");
        test.assertTrue(settings.needs(Signal.LOCAL_SLOPE) && settings.needs(Signal.ENCLOSURE)
                && !settings.needs(Signal.RIVER_INFLUENCE)
                && !settings.needs(Signal.VALLEY_INFLUENCE) && !settings.needs(Signal.LAKE_INFLUENCE),
            "At zero influence only hard limits require samples");
        var terrain = new TerrainConditions(Distribution.TERRAIN, settings.conditions(), 0, .5);
        test.assertTrue(terrain.needs(Signal.RIVER_INFLUENCE), "Terrain-only scoring ignores noise influence");
        for (var signal : Signal.values()) {
            test.assertTrue(!TerrainConditions.noise().needs(signal), "Noise alone requires no terrain samples");
        }

        boolean rejected = false;
        try {
            new TerrainConditions(Distribution.TERRAIN, Map.of(Signal.RIVER_INFLUENCE, slope), .5, .5);
        }
        catch (IllegalArgumentException expected) {
            rejected = true;
        }

        test.assertTrue(rejected, "River influence rejects slope units");
        test.succeed();
    }

    @GameTest
    public void enclosure(GameTestHelper test) {

        test.assertTrue(SurfaceTerrain.enclosure(new double[]{48, 0, 0, 0}) == 0, "A lone cliff is open");
        test.assertTrue(SurfaceTerrain.enclosure(new double[]{24, 24, 0, 0}) == 0, "An open valley has two exits");
        test.assertTrue(SurfaceTerrain.enclosure(new double[]{12, 16, -4, 24}) == 12, "Three rises enclose a bowl");
        test.assertTrue(SurfaceTerrain.enclosure(new double[]{-8, -16, 0, 0}) == -8, "A ridge has negative enclosure");
        test.succeed();
    }

    @GameTest
    public void slopeCalculations(GameTestHelper test) {

        for (String id : List.of("rtg:local_slope", "rtg:broad_slope")) {
            test.assertTrue(!BuiltInRegistries.MATERIAL_CONDITION.containsKey(Identifier.parse(id)),
                "Retired material condition " + id);
        }

        var local = new SurfaceTerrain.Local(fixture(test, 1), Heightmap.Types.WORLD_SURFACE_WG);
        for (int x : new int[]{0, 7, 15}) {
            test.assertTrue(local.slope(x, 0) == 1.0, "Sampler-free slope on a one-block rise");
        }

        var depth = test.getLevel().getChunkSource().randomState().sampler().depth();
        double dx = depth.compute(new DensityFunction.SinglePointContext(108, 128, 200))
            - depth.compute(new DensityFunction.SinglePointContext(92, 128, 200));
        double dz = depth.compute(new DensityFunction.SinglePointContext(100, 128, 208))
            - depth.compute(new DensityFunction.SinglePointContext(100, 128, 192));
        test.assertTrue(SurfaceSlopes.broad(depth, 100, 200) == Math.hypot(dx * 8, dz * 8),
            "Depth gradient over sixteen blocks");
        test.succeed();
    }

    @GameTest
    public void terrainSnapshot(GameTestHelper test) {

        var chunk = fixture(test, 1);
        var zero = DensityFunctions.constant(0);
        var one = DensityFunctions.constant(1);
        var routing = new RiverRouting(one, zero, one);
        var sampler = new Climate.Sampler(zero, zero, one, zero, zero, routing, List.of());
        var terrain = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG, sampler);
        for (int x : new int[]{0, 7, 15}) {
            test.assertTrue(terrain.sample(Signal.ELEVATION, x, 0, 63) == 17 + x, "Sea-relative ground height");
            test.assertTrue(terrain.sample(Signal.LOCAL_SLOPE, x, 0, 0) == 0, "Flat field at the boundary");
            test.assertTrue(terrain.sample(Signal.BROAD_SLOPE, x, 0, 0) == 0, "Flat regional height field");
            test.assertTrue(terrain.sample(Signal.SHELTER, x, 0, 0) == 0, "Flat land has neutral shelter");
            test.assertTrue(terrain.sample(Signal.RIVER_INFLUENCE, x, 0, 0) == 1, "Routed river wins over weirdness");
        }

        var bowl = new Condition(1.0, null, false, null);
        var enclosed = new TerrainConditions(Distribution.TERRAIN, Map.of(Signal.ENCLOSURE, bowl), 1, .5);
        test.assertTrue(terrain.sample(Signal.ENCLOSURE, 8, 8, 63) == 0
                && enclosed.suitability(terrain, 8, 8, 63) < 0,
            "Flat terrain fails a positive enclosure limit regardless of sea level");

        var other = new Climate.Sampler(zero, zero, one, zero, zero, one, List.of());

        // The fixture rises by one block per X while the sampled field is flat.
        for (int distance = 0; distance <= 3; distance++) {
            double expected = distance * 15.0;
            for (int z : new int[]{distance, 15 - distance}) {
                double angle = terrain.sample(Signal.LOCAL_SLOPE, 8, z, 0);
                test.assertTrue(Math.abs(angle - expected) < 1e-9, "Slope blend at distance " + distance);
                test.assertTrue(terrain.local().top(8, z) == 88, "The slope blend preserves actual ground height");
            }
        }

        var dry = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG, other);
        test.assertTrue(dry.riverInfluence(0, 0) == 0 && terrain.riverInfluence(0, 0) == 1,
            "Separate snapshots retain their own sampler and river fallback");

        var fringe = new RiverRouting(one, DensityFunctions.constant(.2), one);
        var bank = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, zero, zero, fringe, List.of()));
        test.assertTrue(bank.sample(Signal.VALLEY_INFLUENCE, 0, 0, 0) > .5 && bank.riverInfluence(0, 0) == 0,
            "Valley influence extends beyond the river channel");
        var channelLimit = new Condition(null, .1, false, null);
        var valley = new Condition(null, null, false, new Preference(Direction.HIGHER, .1, .9, null, null, 1));
        var settings = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.RIVER_INFLUENCE, channelLimit, Signal.VALLEY_INFLUENCE, valley), 1, .5);
        var rule = SurfaceBook.Rule.forest().terrain(settings);
        test.assertTrue(SurfaceRuntime.accepts(rule, bank, 1, 0, 0, 63)
                && !SurfaceRuntime.accepts(rule, terrain, 1, 0, 0, 63)
                && !SurfaceRuntime.accepts(rule, dry, 1, 0, 0, 63),
            "A valley preference and river restriction can select the banks independently");
        test.succeed();
    }

    @GameTest
    public void lakeInfluence(GameTestHelper test) {

        var chunk = fixture(test, 0);
        var zero = DensityFunctions.constant(0);
        var one = DensityFunctions.constant(1);
        var lake = new RiverRouting(one, one, one);
        var river = new RiverRouting(one, zero, zero);
        var basin = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, lake, List.of()));
        var channel = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, river, List.of()));
        var fallback = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, zero, List.of()));
        var preference = new Preference(Direction.HIGHER, .1, .9, null, null, 1);
        var settings = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.LAKE_INFLUENCE, new Condition(null, null, false, preference)), 1, .5);
        var rule = SurfaceBook.Rule.forest().terrain(settings);
        test.assertTrue(basin.valleyInfluence(0, 0) == 0 && basin.riverInfluence(0, 0) == 0
            && SurfaceRuntime.accepts(rule, basin, 1, 0, 0, 63), "Lakes can match outside river valleys");
        test.assertTrue(!SurfaceRuntime.accepts(rule, channel, 1, 0, 0, 63) && channel.riverInfluence(0, 0) == 1,
            "A river alone does not trigger lake influence");
        test.assertTrue(fallback.lakeInfluence(0, 0) == 0, "Without lake routing the lake signal is zero");
        test.succeed();
    }

    @GameTest
    public void terrestrialColumnOwnership(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var stone = JsonParser.parseString(
            "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}");
        var base = new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 2);
        var always = new TerrainConditions(Distribution.TERRAIN, Map.of(), .5, .5);
        var mix = SurfaceBook.Rule.forest().terrain(always).options(
            new Options(Target.BASE, "minecraft:clay", 1, List.of()));
        var rock = new Rock(true, "", 6, List.of(mix.block("minecraft:tuff").options(Options.defaults(Target.BASE))));
        var beds = new Strata(true, List.of(new Layer("minecraft:gold_block", 1)),
            0, 4, new Heights(false, 84, 88));
        var cover = new Cover(true, 35, 0, Heights.defaults(), true);
        var snow = Snow.defaults().line(new SnowLineSettings(true, 88, 88, -.45, .15, 55, 0, 1));
        snow = new Snow(true, false, 0, snow.line(), 0, 32, 1, 32, 8, 0, null);
        String id = "minecraft:plains";
        var stored = new SurfaceBook(Map.of(id, List.of(mix))).base(id, base);
        var inherited = stored.features(id, new BiomeSurfaceSettings(cover, beds));
        for (var book : List.of(stored, inherited)) {
            test.assertTrue(book.features(id).treatment().mode() == Mode.INHERIT
                && BiomeSurfaceRule.route(stone, 63, book) == stone, "Missing treatment inherits native rules");
            test.assertTrue(book.activeRules(id).isEmpty() && !book.hasActiveBase(id),
                "Dormant edits cannot influence snow or shoreline painting");
            test.assertTrue(book.rules(id).equals(List.of(mix)) && book.base(id).equals(base),
                "Inherit preserves the draft");
        }

        for (int i = 0; i < 14; i++) {
            Mode mode = Mode.REPLACE;
            if (i == 0) {
                mode = Mode.INHERIT;
            }
            else if (i == 1) {
                mode = Mode.EXTEND;
            }

            Rock shading = rock;
            Snow cap = null;
            if (i == 5 || i == 6) {
                shading = null;
                cap = snow;
                if (i == 6) {
                    cap = new Snow(false, true, 25, snow.line(), 0, 32, 1, 32, 8, 0, null);
                }
            }
            else if (i == 7) {
                shading = new Rock(true, "", 6, List.of());
            }
            else if (i == 8) {
                shading = new Rock(true, "minecraft:calcite", 6, List.of());
            }
            else if (i == 9) {
                cap = new Snow(false, false, 88, snow.line(), 0, 32, 0, 32, 8, 0, null);
            }
            else if (i == 10) {
                shading = rock.alternate("minecraft:tuff", "minecraft:smooth_basalt");
            }
            else if (i == 11) {
                shading = new Rock(true, "minecraft:stone", 6, List.of())
                    .alternate("minecraft:stone", "minecraft:deepslate");
            }

            boolean rockFirst = i == 4 || i == 7 || i == 8 || i >= 10;
            var treatment = new TerrestrialSurface(mode, shading, cap, rockFirst);
            var features = new BiomeSurfaceSettings(i >= 3 && i < 12 ? cover : null, beds, treatment);
            var ground = i >= 12 ? base.toggleMixesOnly() : base;
            List<SurfaceBook.Rule> rules = List.of(mix, mix.block("minecraft:moss_block"));
            if (i == 12) {
                rules = List.of();
            }

            var book = new SurfaceBook(Map.of(id, rules), null, Map.of(id, ground)).features(id, features);
            test.assertTrue(book.hasActiveBase(id) == (mode == Mode.REPLACE), "Only Replace owns the base");
            test.assertTrue(book.activeRules(id).equals(mode == Mode.INHERIT ? List.of() : rules),
                "Only active mixes affect secondary painters");
            var json = BiomeSurfaceRule.route(stone, 63, book);
            if (mode == Mode.INHERIT) {
                test.assertTrue(json == stone, "Inherit delegates the whole native rule");
            }

            var rule = SurfaceRules.RuleSource.CODEC.parse(ops, json).getOrThrow();
            var chunk = fixture(test, 1);
            var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
            var expected = switch (i) {
                case 0 -> Blocks.STONE;
                case 1, 4, 12 -> Blocks.TUFF;
                case 2, 13 -> Blocks.PODZOL;
                case 3, 7, 9 -> Blocks.GOLD_BLOCK;
                case 8 -> Blocks.CALCITE;
                case 10 -> Blocks.SMOOTH_BASALT;
                case 11 -> Blocks.DEEPSLATE;
                default -> Blocks.SNOW_BLOCK;
            };
            var actual = chunk.getBlockState(new BlockPos(8, 88, 8));
            test.assertTrue(actual.is(expected), "Native treatment " + i + " got " + actual + " expected " + expected);
            if (i == 12 || i == 13) {
                var expectedFiller = i == 12 ? Blocks.TUFF : Blocks.CLAY;
                test.assertTrue(chunk.getBlockState(new BlockPos(8, 87, 8)).is(expectedFiller),
                    "Mix-only cover must preserve the correct filler");
            }

            if (i == 2) {
                test.assertTrue(chunk.getBlockState(new BlockPos(8, 87, 8)).is(Blocks.CLAY)
                    && chunk.getBlockState(new BlockPos(8, 86, 8)).is(Blocks.GOLD_BLOCK), "Winning filler depth");
            }

            if (i == 3) {
                test.assertTrue(chunk.getBlockState(new BlockPos(8, 83, 8)).is(Blocks.TUFF), "Rock outside bands");
            }
        }

        test.succeed();
    }

    @GameTest
    public void groveSnowAndFiller(GameTestHelper test) throws Exception {

        var settings = BaselineGenerationTest.approvedSettings();
        var ground = settings.surface().ground();
        String id = "minecraft:grove";
        var features = ground.features().get(id);
        test.assertTrue(features.treatment().mode() == Mode.REPLACE && !ground.steppedSnow(id),
            "Grove uses authored ground without stepped snow");
        var registry = test.getLevel().registryAccess();
        var biome = registry.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.GROVE);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var compiled = TerrainCompilation.compile(registry, settings);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 123L);
        int outcrops = 0;
        int steepSnow = 0;
        // Sample independent noise patches, including both exposed and sheltered slopes.
        for (int site = 0; site < 24; site++) {
            int slope = site % 3;
            var location = new ChunkPos(site * 13, -site * 7);
            int originX = location.getMinBlockX();
            int originZ = location.getMinBlockZ();
            var chunk = fixture(test, slope, location);
            // Edge slopes also sample the surrounding terrain field.
            var terrain = new SurfaceTerrain(chunk, Heightmap.Types.OCEAN_FLOOR_WG, random.sampler());
            var noise = new NoiseChunk(4, random, originX, originZ, compiled.settings().noiseSettings(),
                Beardifier.EMPTY, compiled.settings(), BiomeSurfaceTest::waterTable, Blender.empty());
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, noise,
                compiled.settings().surfaceRule(), Set.of(biome));
            var pos = new BlockPos.MutableBlockPos();
            for (int x = 0; x < 16; x++) {
                int top = 80 + slope * x;
                for (int z = 0; z < 16; z++) {
                    int bx = originX + x;
                    int bz = originZ + z;
                    var surface = chunk.getBlockState(pos.set(bx, top, bz));
                    if (surface.is(Blocks.SNOW_BLOCK)) {
                        if (terrain.local().slope(bx, bz) >= 1.0) {
                            steepSnow++;
                        }

                        for (int depth = 1; depth <= 8; depth++) {
                            test.assertTrue(chunk.getBlockState(pos.set(bx, top - depth, bz)).is(Blocks.SNOW_BLOCK),
                                "Grove snow retains all eight filler blocks");
                        }
                    }
                    else {
                        test.assertTrue(surface.is(Blocks.STONE), "Grove patch material at " + pos + " was " + surface);
                        test.assertTrue(Math.toDegrees(Math.atan(terrain.local().slope(bx, bz))) >= 35
                            && terrain.shelter(bx, bz) <= 3, "Grove rock requires steep, exposed terrain");
                        test.assertTrue(!chunk.getBlockState(pos.set(bx, top - 1, bz)).is(Blocks.SNOW_BLOCK),
                            "Rock faces have a solid rock backing");
                        outcrops++;
                    }

                    test.assertTrue(chunk.getBlockState(pos.set(bx, top - 9, bz)).is(Blocks.STONE),
                        "Stone below the snowpack");
                    test.assertTrue(ground.initialSnow(id).allowsLayer(surface) == surface.is(Blocks.SNOW_BLOCK),
                        "Initial Grove snow only settles on snow blocks");
                    test.assertTrue(InitialSnow.VANILLA.allowsLayer(surface), "Grove snow restriction opt-out");
                }
            }
        }

        test.assertTrue(!features.cover().enabled() && !features.treatment().rock().enabled(),
            "Only the surface mix exposes Grove rock");
        test.assertTrue(steepSnow > 0, "Steep terrain retains snow between patches");
        test.assertTrue(outcrops > 0, "Exposed Grove slopes have stone patches");
        var book = new BiomeSurfaceRule.Settings(Map.of(id, features), Map.of(id, ground.base(id)));
        var rule = new BiomeSurfaceRule(63, book, SurfaceRules.state(Blocks.POWDER_SNOW.defaultBlockState()));
        var shelf = fixture(test, 0);
        var gap = new BlockPos(8, 78, 8);
        shelf.setBlockState(gap, Blocks.CAVE_AIR.defaultBlockState());
        random.surfaceSystem().buildSurface(random, manager, false, context, shelf, null, rule, Set.of(biome));
        test.assertTrue(shelf.getBlockState(gap).is(Blocks.CAVE_AIR), "Leave the air gap open");
        test.assertTrue(shelf.getBlockState(gap.below()).is(Blocks.SNOW_BLOCK),
            "Native powder on a lower ledge becomes solid snow");
        test.succeed();
    }

    @GameTest
    public void initialSnowFilters(GameTestHelper test) {

        String id = "minecraft:grove";
        var stone = Blocks.STONE.defaultBlockState();
        var snow = Blocks.SNOW_BLOCK.defaultBlockState();
        var allowed = new InitialSnow(InitialSnow.Mode.ALLOWED_BLOCKS, Set.of("stone"));
        var excluded = new InitialSnow(InitialSnow.Mode.EXCLUDED_BLOCKS, allowed.blocks());
        var original = SurfaceBook.empty().initialSnow(id, allowed);
        var book = original.steppedSnow(id, true).initialSnow("minecraft:plains", excluded);
        var json = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        var decoded = SurfaceBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        test.assertTrue(decoded.equals(book) && decoded.steppedSnow(id), "Independent snow settings round trip");
        test.assertTrue(decoded.initialSnow(id).allowsLayer(stone) && !allowed.allowsLayer(snow), "Allowed ground");
        test.assertTrue(!excluded.allowsLayer(stone) && excluded.allowsLayer(snow), "Excluded ground");
        test.assertTrue(original.initialSnow("minecraft:plains").allowsLayer(stone), "Unconfigured uses vanilla");
        test.assertTrue(!new InitialSnow(InitialSnow.Mode.DISABLED, Set.of()).allowsLayer(snow), "Disable layers");
        test.assertTrue(!new InitialSnow(InitialSnow.Mode.ALLOWED_BLOCKS, Set.of()).allowsLayer(stone),
            "Empty allow list rejects all");
        test.assertTrue(new InitialSnow(InitialSnow.Mode.EXCLUDED_BLOCKS, Set.of()).allowsLayer(stone),
            "Empty exclusion list permits all");
        test.succeed();
    }

    @GameTest
    public void peaksSnowAndOpenings(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess();
        var biomes = registry.lookupOrThrow(Registries.BIOME);
        GenerationSettings settings;
        try (var stream = BiomeSurfaceTest.class.getResourceAsStream("/data/rtg/baseline_v1/approved_settings.json");
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            settings = new Gson().fromJson(reader, GenerationSettings.class);
        }

        var compiled = TerrainCompilation.compile(registry, settings);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 123L);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        for (var key : List.of(Biomes.JAGGED_PEAKS, Biomes.FROZEN_PEAKS, Biomes.STONY_PEAKS, Biomes.SNOWY_SLOPES)) {
            var biome = biomes.getOrThrow(key);
            boolean restricted = key.equals(Biomes.JAGGED_PEAKS) || key.equals(Biomes.FROZEN_PEAKS);
            var policy = settings.surface().ground().initialSnow(key.identifier().toString());
            test.assertTrue(policy.allowsLayer(Blocks.SNOW_BLOCK.defaultBlockState()),
                "Painted snow accepts initial layers in " + key);
            for (var block : List.of(Blocks.STONE, Blocks.PACKED_ICE, Blocks.BLUE_ICE)) {
                var ground = block.defaultBlockState();
                test.assertTrue(policy.allowsLayer(ground) == !restricted,
                    "Initial snow restriction on " + block + " in " + key);
                test.assertTrue(InitialSnow.VANILLA.allowsLayer(ground), "Initial snow opt-out in " + key);
            }

            var manager = new BiomeManager(new FixedBiomes(biome), 0);
            var chunk = fixture(test, 1);
            var opening = new BlockPos(8, 86, 8);
            chunk.setBlockState(opening, Blocks.CAVE_AIR.defaultBlockState());
            var noise = new NoiseChunk(4, random, 0, 0, compiled.settings().noiseSettings(), Beardifier.EMPTY,
                compiled.settings(), BiomeSurfaceTest::waterTable, Blender.empty());
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, noise,
                compiled.settings().surfaceRule(), Set.of(biome));
            test.assertTrue(chunk.getBlockState(opening).is(Blocks.CAVE_AIR), "Carved opening in " + key);
        }

        test.succeed();
    }

    private static Aquifer.FluidStatus waterTable(int x, int y, int z) {

        return new Aquifer.FluidStatus(63, Blocks.WATER.defaultBlockState());
    }

    @GameTest
    public void translucentSurfaceProposal(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.FROZEN_PEAKS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        String id = "minecraft:frozen_peaks";
        var base = new SurfaceBook.Base("minecraft:packed_ice", "minecraft:packed_ice", 8);
        var snow = Snow.defaults().line(new SnowLineSettings(true, -64, -64, -.45, .15, 40, 0, 3));
        snow = new Snow(true, false, 190, snow.line(), 0, 32, 1, 32, 8, 0, null);
        for (var mode : Mode.values()) {
            var treatment = new TerrestrialSurface(mode, null, snow, false);
            var settings = new BiomeSurfaceRule.Settings(
                Map.of(id, new BiomeSurfaceSettings(null, null, treatment)), Map.of(id, base));
            for (var proposed : List.of(Blocks.ICE, Blocks.WATER, Blocks.BEDROCK, Blocks.CHEST, Blocks.STONE_SLAB,
                Blocks.POWDER_SNOW)) {
                var rule = new BiomeSurfaceRule(63, settings, SurfaceRules.state(proposed.defaultBlockState()));
                var chunk = fixture(test, 0);
                random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
                var expected = proposed;
                if (mode == Mode.REPLACE && proposed == Blocks.ICE) {
                    expected = Blocks.SNOW_BLOCK;
                    test.assertTrue(chunk.getBlockState(new BlockPos(8, 77, 8)).is(Blocks.PACKED_ICE),
                        "The configured filler starts below the snow cap");
                }

                test.assertTrue(chunk.getBlockState(new BlockPos(8, 80, 8)).is(expected),
                    mode + " handling of native " + proposed);
            }

            var snowBase = new SurfaceBook.Base("minecraft:snow_block", "minecraft:snow_block", 8);
            var solid = new BiomeSurfaceRule.Settings(
                Map.of(id, new BiomeSurfaceSettings(null, null, treatment)), Map.of(id, snowBase));
            var powder = new BiomeSurfaceRule(63, solid, SurfaceRules.state(Blocks.POWDER_SNOW.defaultBlockState()));
            var snowChunk = fixture(test, 0);
            random.surfaceSystem().buildSurface(random, manager, false, context, snowChunk, null, powder, Set.of(biome));
            var expectedSnow = mode == Mode.REPLACE ? Blocks.SNOW_BLOCK : Blocks.POWDER_SNOW;
            test.assertTrue(snowChunk.getBlockState(new BlockPos(8, 80, 8)).is(expectedSnow),
                mode + " handling of native powder snow with an explicit solid snow base");
        }

        test.succeed();
    }

    @GameTest
    public void stonyPeaksCalcite(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess();
        var biome = registry.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.STONY_PEAKS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var compiled = TerrainCompilation.compile(registry, BaselineGenerationTest.approvedSettings());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var pos = new BlockPos.MutableBlockPos();
        int deposits = 0;
        for (int site = 0; site < 5; site++) {
            var location = new ChunkPos(7 * site, -11 * site);
            int bx = location.getMinBlockX();
            int bz = location.getMinBlockZ();
            var chunk = fixture(test, 0, location, 170);
            // A detached floor shares the same calcite noise as the authored surface above it.
            for (int x = bx; x < bx + 16; x++) {
                for (int z = bz; z < bz + 16; z++) {
                    for (int y = 161; y <= 166; y++) {
                        chunk.setBlockState(pos.set(x, y, z), Blocks.CAVE_AIR.defaultBlockState());
                    }
                }
            }

            var noise = new NoiseChunk(4, random, bx, bz, compiled.settings().noiseSettings(), Beardifier.EMPTY,
                compiled.settings(), BiomeSurfaceTest::waterTable, Blender.empty());
            random.surfaceSystem().buildSurface(random, manager, false, context, chunk, noise,
                compiled.settings().surfaceRule(), Set.of(biome));
            for (int x = bx; x < bx + 16; x++) {
                for (int z = bz; z < bz + 16; z++) {
                    test.assertFalse(chunk.getBlockState(pos.set(x, 170, z)).is(Blocks.CALCITE),
                        "Approved Stony Peaks surface excludes calcite");
                    if (chunk.getBlockState(pos.set(x, 160, z)).is(Blocks.CALCITE)) {
                        deposits++;
                    }
                }
            }
        }

        test.assertTrue(deposits > 0, "Detached Stony Peaks floors retain native calcite");
        test.succeed();
    }

    @GameTest
    public void highlandsPortability(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess();
        var biomes = registry.lookupOrThrow(Registries.BIOME);
        var source = biomes.getOrThrow(Biomes.WINDSWEPT_HILLS);
        var settings = BaselineGenerationTest.approvedSettings();
        var original = settings.surface().ground();
        String id = Biomes.WINDSWEPT_HILLS.identifier().toString();
        var destinations = List.of("minecraft:plains");
        if (FabricLoader.getInstance().isModLoaded("biomesoplenty")) {
            destinations = List.of("minecraft:plains", "biomesoplenty:origin_valley");
        }

        for (String destination : destinations) {
            var key = ResourceKey.create(Registries.BIOME, Identifier.parse(destination));

            // Keep the mix IDs fixed to compare identical noise fields across biomes.
            var book = original.base(destination, original.base(id)).features(destination, original.features(id))
                .initialSnow(destination, original.initialSnow(id)).with(destination, original.rules(id));
            var tuning = settings.withSurface(settings.surface().ground(book));
            var compiled = TerrainCompilation.compile(registry, tuning);
            TerraBlenderSurfaces.apply(compiled.settings(), biomes);
            var target = biomes.getOrThrow(key);
            compareHighlands(test, compiled, source, target);
            checkIndependentEdit(test, book, destination, id);
            checkIndependentEdit(test, book, id, destination);
        }

        test.succeed();
    }

    private static void checkIndependentEdit(GameTestHelper test, SurfaceBook book, String edited, String other) {

        var changed = book.base(edited, book.base(edited).top("minecraft:moss_block"))
            .with(edited, List.of(book.rules(edited).getFirst().block("minecraft:ice")));
        var reopened = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(changed), SurfaceBook.class);
        test.assertTrue(reopened.base(edited).equals(changed.base(edited))
            && reopened.rules(edited).equals(changed.rules(edited)), "Edited surface persisted in " + edited);
        test.assertTrue(reopened.base(other).equals(book.base(other)) && reopened.rules(other).equals(book.rules(other))
            && reopened.features(other).equals(book.features(other)), "Independent surface in " + other);
    }

    private static void compareHighlands(GameTestHelper test, TerrainCompilation compiled, Holder<Biome> source,
                                         Holder<Biome> target) {

        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var materials = new HashSet<Block>();
        int transitions = 0;
        boolean filler = false;
        for (long seed : List.of(123L, 4229393607241102979L)) {
            var random = RandomState.create(compiled.settings(), compiled.noises(), seed);
            for (int site = 0; site < 18; site++) {
                var location = new ChunkPos(site * 13, -site * 7);
                int slope = site % 3;
                var reference = highlandsChunk(test, compiled, random, context, source, location, slope);
                var copy = highlandsChunk(test, compiled, random, context, target, location, slope);
                var pos = new BlockPos.MutableBlockPos();
                for (int x = 0; x < 16; x++) {
                    int top = 130 + slope * x;
                    int bx = location.getMinBlockX() + x;
                    for (int z = 0; z < 16; z++) {
                        int bz = location.getMinBlockZ() + z;
                        var surface = reference.getBlockState(pos.set(bx, top, bz));
                        materials.add(surface.getBlock());
                        if (surface.is(Blocks.GRASS_BLOCK) && reference.getBlockState(pos.below()).is(Blocks.TUFF)) {
                            filler = true;
                        }

                        if (z > 0 && reference.getBlockState(pos.set(bx, top, bz - 1)) != surface) {
                            transitions++;
                        }

                        for (int depth = 0; depth <= 16; depth++) {
                            pos.set(bx, top - depth, bz);
                            var expected = reference.getBlockState(pos);
                            var actual = copy.getBlockState(pos);
                            if (!expected.equals(actual)) {
                                test.fail("Highlands mismatch in " + target.unwrapKey().orElseThrow() + " at " + pos
                                    + " seed " + seed + " expected " + expected + " got " + actual);
                            }
                        }
                    }
                }
            }
        }

        test.assertTrue(filler && transitions > 0 && materials.containsAll(List.of(Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT,
            Blocks.STONE, Blocks.ANDESITE, Blocks.COBBLESTONE, Blocks.TUFF)), "Highlands surface coverage " + materials);
    }

    private static ProtoChunk highlandsChunk(GameTestHelper test, TerrainCompilation compiled, RandomState random,
                                             WorldGenerationContext context, Holder<Biome> biome, ChunkPos location,
                                             int slope) {

        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var chunk = fixture(test, slope, location, 130);
        var noise = new NoiseChunk(4, random, location.getMinBlockX(), location.getMinBlockZ(),
            compiled.settings().noiseSettings(), Beardifier.EMPTY, compiled.settings(), BiomeSurfaceTest::waterTable,
            Blender.empty());
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, noise,
            compiled.settings().surfaceRule(), Set.of(biome));
        return chunk;
    }

    @GameTest
    public void modSurfacePriority(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess();
        var biomes = registry.lookupOrThrow(Registries.BIOME);
        String id = "biomesoplenty:origin_valley";
        var key = ResourceKey.create(Registries.BIOME, Identifier.parse(id));
        if (!FabricLoader.getInstance().isModLoaded("biomesoplenty")) {
            test.succeed();
            return;
        }

        var biome = biomes.getOrThrow(key);
        var beachKey = ResourceKey.create(Registries.BIOME, Identifier.parse("biomesoplenty:gravel_beach"));
        var beach = biomes.getOrThrow(beachKey);
        var tuning = BaselineGenerationTest.approvedSettings();
        var nativeRules = TerrainCompilation.compile(registry, tuning);
        TerraBlenderSurfaces.apply(nativeRules.settings(), biomes);
        var original = modColumn(test, nativeRules, biome);
        var shore = modColumn(test, nativeRules, beach);
        // Stay above the preliminary surface so native floor rules run.
        var top = new BlockPos(8, 200, 8);
        test.assertTrue(shore.getBlockState(top).is(Blocks.GRAVEL), "Gravel beach fixture " + shore.getBlockState(top));

        var stone = new SurfaceBook.Rule("test:stone", true, "minecraft:calcite", List.of("minecraft:stone"),
            12, 8, 0, 1, 1, SurfaceBook.Selection.BELOW).options(Options.defaults(Target.SELECTED));
        var rock = new Rock(true, "", 10, List.of(stone));
        var inherit = new TerrestrialSurface(Mode.INHERIT, null, null, false);
        var extend = inherit.mode(Mode.EXTEND);
        for (var treatment : List.of(inherit, extend, extend.rock(rock), inherit.mode(Mode.REPLACE))) {
            var mode = treatment.mode();
            var features = new BiomeSurfaceSettings(null, null, treatment);
            var ground = tuning.surface().ground().features(id, features)
                .base(id, new SurfaceBook.Base("minecraft:ice", "minecraft:tuff", 2));
            var compiled = TerrainCompilation.compile(registry, tuning.withSurface(tuning.surface().ground(ground)));
            TerraBlenderSurfaces.apply(compiled.settings(), biomes);
            var first = compiled.settings().surfaceRule();
            TerraBlenderSurfaces.apply(compiled.settings(), biomes);
            test.assertTrue(compiled.settings().surfaceRule() == first, "Rebinding preserves the dispatcher");
            var result = modColumn(test, compiled, biome);
            var adjacent = modColumn(test, compiled, beach);
            boolean shade = mode == Mode.EXTEND && treatment.rock().enabled();
            if (shade) {
                test.assertTrue(original.getBlockState(top.below(8)).is(Blocks.STONE), "Native stone fixture");
            }

            for (int i = 0; i <= 10; i++) {
                var pos = top.below(i);
                var expected = original.getBlockState(pos);
                if (mode == Mode.REPLACE && i <= 2) {
                    expected = i == 0 ? Blocks.ICE.defaultBlockState() : Blocks.TUFF.defaultBlockState();
                }

                if (shade && i < rock.depth() && expected.is(Blocks.STONE)) {
                    expected = Blocks.CALCITE.defaultBlockState();
                }

                test.assertTrue(result.getBlockState(pos).equals(expected),
                    mode + " at depth " + i + " expected " + expected + " got " + result.getBlockState(pos));
                test.assertTrue(adjacent.getBlockState(pos).equals(shore.getBlockState(pos)),
                    "Unconfigured gravel beach at depth " + i + " with " + mode);
            }
        }

        test.succeed();
    }

    private static ProtoChunk modColumn(GameTestHelper test, TerrainCompilation compiled, Holder<Biome> biome) {

        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var chunk = fixture(test, 0, new ChunkPos(0, 0), 200);
        var noise = new NoiseChunk(4, random, 0, 0, compiled.settings().noiseSettings(), Beardifier.EMPTY,
            compiled.settings(), BiomeSurfaceTest::waterTable, Blender.empty());
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, noise,
            compiled.settings().surfaceRule(), Set.of(biome));
        return chunk;
    }

    @GameTest
    public void selectedGroundPerColumn(GameTestHelper test) throws Exception {

        var disabled = groundRule("minecraft:stone", "minecraft:gold_block").enabled(false);
        var otherNamespace = groundRule("example:stone", "minecraft:diamond_block");
        var stone = groundRule("minecraft:stone", "minecraft:andesite");
        var dirt = groundRule("minecraft:dirt", "minecraft:podzol");
        var fallback = groundRule("minecraft:clay", "minecraft:gravel").options(Options.defaults(Target.ANY));
        var chunk = paintGround(test, List.of(disabled, otherNamespace, stone, dirt, fallback));

        // The native proposal changes at Y 88 within the same surface walk.
        for (int x = 0; x < 16; x++) {
            var expected = x < 8 ? Blocks.ANDESITE : Blocks.PODZOL;
            for (int z = 0; z < 16; z++) {
                test.assertTrue(chunk.getBlockState(new BlockPos(x, 80 + x, z)).is(expected),
                    "Selected ground at " + x + ", " + z);
            }
        }

        test.succeed();
    }

    @GameTest
    public void mixedGroundTargets(GameTestHelper test) throws Exception {

        var miss = groundRule("minecraft:grass_block", "minecraft:gold_block");
        var dirt = groundRule("minecraft:dirt", "minecraft:podzol");
        var base = groundRule("minecraft:clay", "minecraft:tuff").options(Options.defaults(Target.BASE));
        var later = groundRule("minecraft:stone", "minecraft:andesite");
        var chunk = paintGround(test, List.of(miss, dirt, base, later));
        test.assertTrue(chunk.getBlockState(new BlockPos(3, 83, 8)).is(Blocks.TUFF),
            "Base applies after selected misses and wins over a later match");
        test.assertTrue(chunk.getBlockState(new BlockPos(9, 89, 8)).is(Blocks.PODZOL),
            "Selected match wins before base");

        var any = base.options(Options.defaults(Target.ANY));
        var unrestricted = paintGround(test, List.of(any, dirt));
        test.assertTrue(unrestricted.getBlockState(new BlockPos(9, 89, 8)).is(Blocks.TUFF),
            "Any ignores the selected block list");

        var unchanged = paintGround(test, List.of(miss, dirt));
        test.assertTrue(unchanged.getBlockState(new BlockPos(3, 83, 8)).is(Blocks.STONE),
            "All misses retain the native proposal");
        test.succeed();
    }

    private static SurfaceBook.Rule groundRule(String ground, String block) {

        return new SurfaceBook.Rule(block, true, block, List.of(ground),
            32, 8, 0, -1, -1, SurfaceBook.Selection.ABOVE);
    }

    private static ProtoChunk paintGround(GameTestHelper test, List<SurfaceBook.Rule> mixes) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var treatment = new TerrestrialSurface(Mode.REPLACE, null, null, false);
        var features = new BiomeSurfaceSettings(null, null, treatment);
        var settings = new BiomeSurfaceRule.Settings(Map.of("minecraft:plains", features),
            Map.of("minecraft:plains", new SurfaceBook.Base("", "", 0)), Map.of("minecraft:plains", mixes));
        var normal = SurfaceRules.sequence(
            SurfaceRules.ifTrue(SurfaceRules.yBlockCheck(VerticalAnchor.absolute(88), 0),
                SurfaceRules.state(Blocks.DIRT.defaultBlockState())),
            SurfaceRules.state(Blocks.STONE.defaultBlockState()));
        var rule = new BiomeSurfaceRule(63, settings, normal);
        var chunk = fixture(test, 1);
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
        return chunk;
    }

    @GameTest
    public void nativeMaterialPlacement(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var strata = new Strata(true, List.of(new Layer("minecraft:gravel", 1)),
            0, 4, new Heights(false, 60, 78));
        var treatment = new TerrestrialSurface(Mode.REPLACE, null, null, false);
        var features = new BiomeSurfaceSettings(null, strata, treatment);
        var base = new SurfaceBook.Base("minecraft:ice", "minecraft:stone_slab", 1);
        var settings = new BiomeSurfaceRule.Settings(Map.of("minecraft:plains", features),
            Map.of("minecraft:plains", base));
        var rule = new BiomeSurfaceRule(63, settings, SurfaceRules.state(Blocks.STONE.defaultBlockState()));
        var chunk = fixture(test, 0);
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(biome));
        test.assertTrue(chunk.getBlockState(new BlockPos(8, 80, 8)).is(Blocks.ICE), "Authored ice top");
        test.assertTrue(chunk.getBlockState(new BlockPos(8, 79, 8)).is(Blocks.STONE_SLAB), "Partial filler");
        test.assertTrue(chunk.getBlockState(new BlockPos(8, 78, 8)).is(Blocks.GRAVEL), "Supported gravel bed");
        test.assertTrue(chunk.getBlockState(new BlockPos(8, 60, 8)).is(Blocks.STONE), "Unsupported bed left intact");
        test.succeed();
    }

    @GameTest
    public void inheritedFiller(GameTestHelper test) {

        var world = test.getLevel();
        var top = test.absolutePos(new BlockPos(0, 5, 0));
        var mix = SurfaceBook.Rule.forest().block("minecraft:gravel");
        for (int i = 0; i < 3; i++) {
            world.setBlock(top, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            for (int depth = 1; depth <= 5; depth++) {
                var material = depth == 3 ? Blocks.CALCITE : Blocks.DIRT;
                world.setBlock(top.below(depth), material.defaultBlockState(), 2);
            }

            var rule = mix;
            if (i > 0) {
                List<String> extra = i == 1 ? List.of() : List.of("minecraft:calcite");
                rule = mix.options(new Options(Target.SELECTED, "minecraft:gravel", 4, extra));
            }

            test.assertTrue(SurfaceRuntime.extend(world, top, rule), "Eligible top");
            int count = i * 2;
            for (int depth = 0; depth <= 5; depth++) {
                var expected = depth == 3 ? Blocks.CALCITE : Blocks.DIRT;
                if (depth <= count) {
                    expected = Blocks.GRAVEL;
                }

                test.assertTrue(world.getBlockState(top.below(depth)).is(expected), "Filler stop " + i + "/" + depth);
            }
        }

        world.setBlock(top, Blocks.BEDROCK.defaultBlockState(), 2);
        test.assertTrue(!SurfaceRuntime.extend(world, top, mix), "Bedrock is protected");
        test.succeed();
    }

    @GameTest
    public void authoredMaterials(GameTestHelper test) {

        for (String id : List.of("ice", "stone_slab", "glass", "soul_sand", "powder_snow", "oak_leaves",
            "glowstone", "magma_block", "bedrock", "tnt", "farmland")) {
            test.assertTrue(SurfaceMaterial.resolve("minecraft:" + id) != null, "Allowed material " + id);
        }

        for (String id : List.of("air", "void_air", "cave_air", "chest", "water", "lava", "oak_door",
            "sunflower", "red_bed", "nether_portal", "moving_piston", "piston_head", "structure_void")) {
            test.assertTrue(SurfaceMaterial.resolve("minecraft:" + id) == null, "Restricted material " + id);
        }

        test.assertTrue(SurfaceMaterial.resolve("example:absent") == null, "Missing blocks are skipped");
        var world = test.getLevel();
        var top = test.absolutePos(new BlockPos(0, 5, 0));
        var gravel = SurfaceBook.Rule.forest().block("minecraft:gravel");
        world.setBlock(top, Blocks.STONE.defaultBlockState(), 2);
        world.setBlock(top.below(), Blocks.AIR.defaultBlockState(), 2);
        test.assertTrue(!SurfaceRuntime.extend(world, top, gravel), "Unsupported gravel is skipped");
        world.setBlock(top.below(), Blocks.STONE_SLAB.defaultBlockState(), 2);
        test.assertTrue(!SurfaceRuntime.extend(world, top, gravel), "Bottom slab cannot support gravel");
        world.setBlock(top.below(), Blocks.GLASS.defaultBlockState(), 2);
        test.assertTrue(SurfaceRuntime.extend(world, top, gravel), "Glass supports gravel");
        var flower = gravel.block("minecraft:poppy");
        test.assertTrue(!SurfaceRuntime.extend(world, top, flower), "Flower cannot survive on glass");
        world.setBlock(top.below(), Blocks.DIRT.defaultBlockState(), 2);
        var hollow = gravel.options(new Options(Target.SELECTED, "minecraft:stone_slab", 1, List.of()));
        test.assertTrue(!SurfaceRuntime.extend(world, top, hollow) && world.getBlockState(top.below()).is(Blocks.DIRT),
            "A filler override cannot undermine a gravel top");
        test.assertTrue(SurfaceRuntime.extend(world, top, flower), "Flower can survive on dirt");
        world.setBlock(top, Blocks.STONE.defaultBlockState(), 2);
        test.assertTrue(SurfaceRuntime.extend(world, top, gravel.block("minecraft:ice")), "Ice can be placed");
        test.assertTrue(!SurfaceRuntime.extend(world, top, gravel), "Existing ice is still protected");
        var strata = new Strata(true, List.of(new Layer("minecraft:ice", 2),
            new Layer("minecraft:gravel", 1)), 0, 4, Heights.defaults());
        var beds = strata.beds();
        test.assertTrue(beds.length == 3 && beds[1].is(Blocks.ICE) && beds[2].is(Blocks.GRAVEL),
            "Biome strata accept transparent and falling blocks");
        test.succeed();
    }

    @GameTest
    public void terrestrialData(GameTestHelper test) throws Exception {

        var options = new Options(Target.SELECTED, "minecraft:dirt", 2, List.of("example:loam"));
        var mix = SurfaceBook.Rule.forest().options(options).ground(List.of("example:ash"));
        var rock = new Rock(true, "", 6, List.of(mix.duplicate()));
        var treatment = new TerrestrialSurface(Mode.REPLACE, rock, Snow.defaults(), true);
        var features = new BiomeSurfaceSettings(Cover.defaults().angular(), null, treatment);
        var book = new SurfaceBook(Map.of("example:caldera", List.of(mix))).features("example:caldera", features);
        var saved = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        test.assertTrue(book.equals(SurfaceBook.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow()),
            "Modded biomes and missing block references survive a round trip");
        var preset = GenerationSettings.completePreset();
        var ground = preset.surface().ground().features("minecraft:plains", features)
            .features("example:caldera", features);
        TerrainCompilation.compile(test.getLevel().registryAccess(),
            preset.withSurface(preset.surface().ground(ground)));
        test.succeed();
    }

    @GameTest
    public void snowDistribution(GameTestHelper test) {

        var terrain = new SurfaceTerrain(fixture(test, 0), Heightmap.Types.OCEAN_FLOOR_WG, null);
        var excluded = new TerrainConditions(Distribution.NOISE_AND_TERRAIN,
            Map.of(Signal.ELEVATION, new Condition(90.0, null, false, null)), .5, .5);
        var full = Snow.defaults();
        test.assertTrue(!TerrestrialColumn.covered(full.terrain(excluded), terrain, 1, 0, 0, 63),
            "Full coverage respects terrain limits");
        for (double fraction : new double[]{0, .25, .5, .75, 1}) {
            var settings = new Snow(false, false, 80, full.line(), 0, 32, fraction, 32, 8, .2, null);
            int hits = 0;
            for (int x = -128; x < 128; x++) {
                for (int z = -128; z < 128; z++) {
                    if (TerrestrialColumn.covered(settings, terrain, 31, x * 5, z * 5, 63)) {
                        hits++;
                    }
                }
            }

            double tolerance = fraction == 0 || fraction == 1 ? 0 : .06;
            test.assertTrue(Math.abs(hits / 65536.0 - fraction) <= tolerance,
                "Snow coverage " + fraction + ": " + hits);
        }

        test.succeed();
    }

    @GameTest
    public void steppedSnowHeight(GameTestHelper test) {

        for (int step = 0; step < 8; step++) {
            double fraction = (step + 0.5) / 8;
            double solid = 4 * fraction;
            double above = fraction - 1;
            test.assertTrue(SnowSurfacePainter.layers(solid, above, fraction) == step,
                "Compressed air density must preserve snow step " + step);
        }

        test.assertTrue(SnowSurfacePainter.layers(0.5, -0.125, 0.5) == 4, "Half a block needs four layers");
        test.assertTrue(SnowSurfacePainter.layers(0.5, 0, 1) == 7, "Exact upper edge stays below a full block");
        test.assertTrue(SnowSurfacePainter.layers(-1, -2, 0.5) == -1, "No cap over a cut");
        test.assertTrue(SnowSurfacePainter.layers(1, 0.1, 0.5) == -1, "No cap inside solid terrain");
        test.assertTrue(SnowSurfacePainter.layers(Double.NaN, -1, 0.5) == -1, "Reject invalid density");
        for (double fraction : new double[]{-0.1, 0, 1.1, Double.NaN}) {
            test.assertTrue(SnowSurfacePainter.layers(1, -3, fraction) == 2,
                "Keep the density crossing when the terrain height is outside this block");
        }

        test.succeed();
    }

    @GameTest
    public void coverAndStrata(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var base = new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 2);
        var stone = JsonParser.parseString(
            "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}");
        var normal = SurfaceRules.RuleSource.CODEC.parse(ops, stone).getOrThrow();
        var replace = new TerrestrialSurface(Mode.REPLACE, null, null, false);
        for (boolean cover : new boolean[]{false, true}) {
            for (boolean strata : new boolean[]{false, true}) {
                for (int slope : new int[]{0, 1}) {
                    for (boolean inRange : new boolean[]{false, true}) {
                        var heights = new Heights(true, 0, 4096);
                        if (!inRange) {
                            heights = new Heights(false, 120, 130);
                        }

                        var features = new BiomeSurfaceSettings(new Cover(cover, .5, 0, heights),
                            new Strata(strata, List.of(new Layer("minecraft:gold_block", 2),
                                new Layer("minecraft:diamond_block", 3)), 0, 4, heights), replace);
                        var book = new SurfaceBook(Map.of(), null, Map.of("minecraft:plains", base))
                            .features("minecraft:plains", features);
                        var roundTrip = SurfaceBook.CODEC.parse(JsonOps.INSTANCE,
                            SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow()).getOrThrow();
                        test.assertTrue(roundTrip.equals(book), "Surface book round trip keeps independent settings");
                        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
                        var chunk = fixture(test, slope);
                        var columns = new SurfaceColumns(chunk, random.getOrCreateNoise(Noises.SURFACE),
                            random.sampler());
                        var rule = new BiomeSurfaceRule(63, new BiomeSurfaceRule.Settings(book.features(), book.base()),
                            normal);
                        var decoded = BiomeSurfaceRule.CODEC.codec().parse(ops,
                            BiomeSurfaceRule.CODEC.codec().encodeStart(ops, rule).getOrThrow()).getOrThrow();
                        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, decoded,
                            Set.of(biome));
                        for (int x = 0; x < 16; x++) {
                            int top = 80 + slope * x;
                            boolean exposed = columns.exposed(features.cover(), x, 8, 63);
                            if (x >= 3 && x <= 12) {
                                test.assertTrue(exposed == (cover && slope == 1 && inRange),
                                    "Interior slope follows the generated blocks");
                            }

                            for (int y = top - 5; y <= top; y++) {
                                var expected = Blocks.STONE;
                                if (strata && inRange && (exposed || y < top - 2)) {
                                    expected = Math.floorMod(y, 5) < 2 ? Blocks.GOLD_BLOCK : Blocks.DIAMOND_BLOCK;
                                }
                                else if (!exposed && y == top) {
                                    expected = Blocks.GRASS_BLOCK;
                                }
                                else if (!exposed && y >= top - 2) {
                                    expected = Blocks.DIRT;
                                }

                                var actual = chunk.getBlockState(new BlockPos(x, y, 8));
                                test.assertTrue(actual.is(expected), "Native surface: cover=" + cover + " strata="
                                    + strata + " slope=" + slope + " inRange=" + inRange + " y=" + y
                                    + " expected=" + expected + " actual=" + actual);
                            }
                        }
                    }
                }
            }
        }

        var cave = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.LUSH_CAVES);
        var layered = new BiomeManager(new LayeredBiomes(biome, cave), 0);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        checkBiomeChanges(test, random, context, layered, normal, biome, cave);

        var cover = new Cover(true, .5, 0, new Heights(true, 2, 4));
        test.assertTrue(!cover.exposed(1, 0, 64, 63) && cover.exposed(1, 0, 65, 63)
                && cover.exposed(1, 0, 67, 63) && !cover.exposed(1, 0, 68, 63),
            "Sea-relative bounds are inclusive and independent of absolute height");
        var old = RecipeBook.GSON.toJsonTree(new SurfaceBook(Map.of())).getAsJsonObject();
        old.remove("features");
        test.assertTrue(RecipeBook.GSON.fromJson(old, SurfaceBook.class).features().isEmpty(),
            "Older books opt no biome into the new system");
        test.succeed();
    }

    private static void checkBiomeChanges(GameTestHelper test, RandomState random, WorldGenerationContext context,
                                          BiomeManager manager, SurfaceRules.RuleSource normal, Holder<Biome> plains,
                                          Holder<Biome> cave) {

        var chunk = fixture(test, 0);
        var strata = new Strata(true, List.of(new Layer("minecraft:gold_block", 1)),
            0, 4, new Heights(false, 60, 80));
        var replace = new TerrestrialSurface(Mode.REPLACE, null, null, false);
        var settings = new BiomeSurfaceRule.Settings(Map.of("minecraft:plains",
            new BiomeSurfaceSettings(null, strata, replace)),
            Map.of("minecraft:plains", new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 0)));
        var rule = new BiomeSurfaceRule(63, settings, normal);
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(plains, cave));

        // Returning to Plains below a cave biome does not start another outdoor surface.
        boolean crossedCave = false;
        boolean returned = false;
        boolean painted = false;
        for (int y = 79; y >= 60; y--) {
            var position = new BlockPos(8, y, 8);
            if (!manager.getBiome(position).is(Biomes.PLAINS)) {
                crossedCave = true;
            }
            else if (crossedCave) {
                returned = true;
            }
            else {
                painted = true;
            }

            var expected = crossedCave ? Blocks.STONE : Blocks.GOLD_BLOCK;
            test.assertTrue(chunk.getBlockState(position).is(expected), "Connected strata at Y " + y);
        }

        test.assertTrue(painted && returned, "Fixture crosses from Plains through a cave and back");
    }

    private record LayeredBiomes(Holder<Biome> plains, Holder<Biome> cave) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return y >= 17 && y < 19 ? cave : plains;
        }
    }

    private static ProtoChunk fixture(GameTestHelper test, int slope) {

        return fixture(test, slope, new ChunkPos(0, 0));
    }

    private static ProtoChunk fixture(GameTestHelper test, int slope, ChunkPos location) {

        return fixture(test, slope, location, 80);
    }

    private static ProtoChunk fixture(GameTestHelper test, int slope, ChunkPos location, int height) {

        var chunk = new ProtoChunk(location, UpgradeData.EMPTY, test.getLevel(),
            PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
        var position = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 60; y <= height + slope * x; y++) {
                    position.set(location.getMinBlockX() + x, y, location.getMinBlockZ() + z);
                    chunk.setBlockState(position, Blocks.STONE.defaultBlockState());
                }
            }
        }

        Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    private record FixedBiomes(Holder<Biome> biome) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return biome;
        }
    }
}
