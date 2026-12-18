package com.whichonespink.rtg.decoration.region;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionGeometry;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.region.RegionalBook;

final class RegionalExecutionTest implements InvocationHandler {

    private static final long SEED = 4229393607241102979L;
    private static final String BIOME = "minecraft:forest";
    private static final ThreadLocal<List<String>> PLACED = new ThreadLocal<>();
    private static boolean registered;
    private final Holder.Reference<Biome> biome = Holder.Reference.createStandAlone(null,
        ResourceKey.create(Registries.BIOME, Identifier.parse(BIOME)));

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {

        return switch (method.getName()) {
            case "getSeed" -> SEED;
            case "getHeight" -> 80;
            case "getMinY" -> -64;
            case "getMaxY" -> 320;
            case "hasChunk" -> true;
            case "getBiome" -> biome;
            default -> throw new AssertionError("Unexpected world query: " + method.getName());
        };
    }

    private static WorldGenLevel world() {

        if (!registered) {
            BrushRegistry.register("test:regional_counter", RegionalExecutionTest::place);
            registered = true;
        }

        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
            new Class<?>[]{WorldGenLevel.class}, new RegionalExecutionTest());
    }

    private static boolean place(WorldGenLevel world, BlockPos pos, String biome, Brush brush, Random random) {

        if (brush.name().equals("Failure fixture")) {
            throw new IllegalStateException("Expected fixture failure");
        }

        PLACED.get().add(pos.getX() + ":" + pos.getZ() + ":" + random.nextLong());
        return true;
    }

    private static Brush brush(double attempts, double patch) {

        return new Brush("same-brush", "Counter", "test:regional_counter", true,
            new BrushDistribution(attempts, 64, patch), new JsonObject());
    }

    static void legacy() {

        WorldGenLevel world = world();
        for (int chunk = -20; chunk <= 20; chunk++) {
            BlockPos origin = new BlockPos(chunk * 16, 0, -chunk * 32);
            Brush brush = brush(12.5, .6);
            var recipe = new BiomeRecipe(false, false, Map.of(), List.of(brush));
            var frame = new ChunkDecorationContext(RecipeBook.empty(), world, origin,
                GenerationPolicies.gameplayFriendly());
            var actual = new ArrayList<String>();
            PLACED.set(actual);
            RegionalRecipeExecutor.execute(frame, BIOME, recipe);
            var random = new Random(
                GenerationSeed.derive(SEED, BIOME + "/" + brush.id(), origin.getX(), origin.getZ()));
            int attempts = (int) brush.attempts() + (random.nextDouble() < brush.attempts() % 1 ? 1 : 0);
            var expected = new ArrayList<String>();
            for (int i = 0; i < attempts; i++) {
                int x = origin.getX() + random.nextInt(16);
                int z = origin.getZ() + random.nextInt(16);
                double noise = (OpenSimplex2S.noise2(GenerationSeed.derive(SEED, brush.id(), 0, 0),
                    x / brush.patchScale(), z / brush.patchScale()) + 1) * .5;
                if (random.nextDouble() > 1 - brush.patchStrength() + brush.patchStrength()
                    * Math.clamp((noise - .3) / .4, 0, 1)) {
                    continue;
                }

                expected.add(x + ":" + z + ":" + random.nextLong());
            }

            check(actual.equals(expected), "Legacy anchor and shape random stream changed");
            actual.clear();
            var explicit = recipe.variants(List.of(new DecorationVariant("rtg:off", List.of()),
                new DecorationVariant("rtg:only", List.of(brush))));
            var regions = RegionalBook.empty().with(BIOME, List.of(new RegionVariant("rtg:off", 0),
                new RegionVariant("rtg:only", 1)));
            var single = new ChunkDecorationContext(RecipeBook.empty(), world, origin,
                GenerationPolicies.gameplayFriendly(), regions);
            RegionalRecipeExecutor.execute(single, BIOME, explicit);
            check(actual.equals(expected), "Single eligible variant must retain legacy path");
            actual.clear();
            var shared = regions.with(BIOME, List.of(new RegionVariant("rtg:a", 1), new RegionVariant("rtg:b", 1)));
            var inherited = new ChunkDecorationContext(RecipeBook.empty(), world, origin,
                GenerationPolicies.gameplayFriendly(), shared);
            var dormant = recipe.save(new DecorationVariant("rtg:a", true, List.of()));
            RegionalRecipeExecutor.execute(inherited, BIOME, dormant);
            check(actual.equals(expected), "Shared base runs once with unchanged random draws");
        }

        PLACED.remove();
    }

    static void thinning() {

        WorldGenLevel world = world();
        var regions = new BiomeRegions(SEED, BIOME, new RegionGeometry(256, .4), List.of(
            new RegionVariant("rtg:a", 1), new RegionVariant("rtg:b", 1)));
        var a = new RegionalPlacement(regions, SEED, BIOME, "rtg:a", "same-brush");
        var b = new RegionalPlacement(regions, SEED, BIOME, "rtg:b", "same-brush");
        check(a.seed("opportunities", 0, 0) != b.seed("opportunities", 0, 0),
            "Duplicate brush IDs share random streams");
        var random = new Random(812);
        int count = 0;
        int identicalCount = 0;
        double expected = 0;
        for (int chunk = 0; chunk < 1500; chunk++) {
            int x = (random.nextInt(4000) - 2000) * 16;
            int z = (random.nextInt(4000) - 2000) * 16;
            var frame = new ChunkDecorationContext(RecipeBook.empty(), world, new BlockPos(x, 0, z),
                GenerationPolicies.gameplayFriendly());
            var output = new ArrayList<String>();
            PLACED.set(output);
            BrushExecutor.execute(frame, BIOME, brush(8, 0), List.of(), a);
            BrushExecutor.execute(frame, BIOME, brush(24, 0), List.of(), b);
            check(frame.regionalPlacement == null && frame.brush == null, "Brush context leaked");
            count += output.size();
            double weight = regions.sample(x + 7.5, z + 7.5).weight("rtg:a");
            expected += weight * 8 + (1 - weight) * 24;
            var identical = new ArrayList<String>();
            PLACED.set(identical);
            BrushExecutor.execute(frame, BIOME, brush(16, 0), List.of(), a);
            BrushExecutor.execute(frame, BIOME, brush(16, 0), List.of(), b);
            identicalCount += identical.size();
            if (chunk < 25) {
                var repeat = new ArrayList<String>();
                PLACED.set(repeat);
                BrushExecutor.execute(frame, BIOME, brush(8, 0), List.of(), a);
                BrushExecutor.execute(frame, BIOME, brush(24, 0), List.of(), b);
                check(output.equals(repeat), "Repeat generation changed candidates");
            }
        }

        check(Math.abs(count - expected) < expected * .025, "Weighted density doubled or thinned twice");
        check(Math.abs(identicalCount - 1500 * 16) < 1500 * 16 * .025,
            "Identical recipes must not double density");
        var site = regions.site(0, 0);
        var pureGate = new RegionalPlacement(regions, SEED, BIOME, site.variant(), "same-brush");
        var frame = new ChunkDecorationContext(RecipeBook.empty(), world,
            new BlockPos((int) site.x() / 16 * 16, 0, (int) site.z() / 16 * 16), GenerationPolicies.gameplayFriendly());
        var failure = new Brush("same-brush", "Failure fixture", "test:regional_counter", true,
            new BrushDistribution(32, 64, 0), new JsonObject());
        frame.regionalPlacement = a;
        boolean threw = false;
        try {
            BrushExecutor.execute(frame, BIOME, failure, List.of(), pureGate);
        }
        catch (IllegalStateException expectedFailure) {
            threw = true;
        }

        check(threw && frame.regionalPlacement == a && frame.brush == null, "Failure leaked regional context");
        PLACED.remove();
    }

    static void locality() {

        var identities = new ArrayList<RegionVariant>();
        for (int i = 0; i < 10; i++) {
            identities.add(new RegionVariant("rtg:v" + i, 1));
        }

        var regions = new BiomeRegions(SEED, BIOME, new RegionGeometry(64, .4), identities);
        var random = new Random(501);
        for (int i = 0; i < 150; i++) {
            double x = random.nextInt(20000) - 10000;
            double z = random.nextInt(20000) - 10000;
            double radius = i % 2 == 0 ? 11 : 153;
            var local = regions.contributors(x, z, radius);
            for (int point = 0; point < 150; point++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double distance = random.nextDouble() * radius;
                var sample = regions.sample(x + Math.cos(angle) * distance, z + Math.sin(angle) * distance);
                check(local.containsAll(sample.weights().keySet()), "Local pruning discarded an anchor contributor");
            }

            var gate = new RegionalPlacement(regions, SEED, BIOME, "rtg:v0", "same-brush");
            int ax = (int) x;
            int az = (int) z;
            boolean first = gate.accepts(ax, az, 0);
            for (int neighbouringChunk = -2; neighbouringChunk <= 2; neighbouringChunk++) {
                var reconstructed = new RegionalPlacement(regions, SEED, BIOME, "rtg:v0", "same-brush");
                check(first == reconstructed.accepts(ax, az, 0), "Cross-chunk anchor decision differs");
                check(gate.seed("socotra-site", ax, az) == reconstructed.seed("socotra-site", ax, az),
                    "Cross-chunk shape seed differs");
            }
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
