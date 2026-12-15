package com.whichonespink.rtg.biome.placement.wetland;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.PlacementTrace;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.wetland.WetlandTerrainQueries.Context;

/**
 * Checks wetland suitability, neighbour support and variant continuity.
 *
 * <p>Fixed samplers protect regional and interpolated values. Controlled neighbours record search
 * order and diagnostic traces, including cached rejection results. Additional fixtures check lazy
 * suitability, sampling order and cache lifetimes across sampler changes.</p>
 */
public final class WetlandPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        var placement = new WetlandPlacement();
        for (var sampler : new Climate.Sampler[] { first, second, first }) {
            for (int x : new int[] { -129, -65, -64, -1, 0, 1, 63, 64, 129 }) {
                for (int z : new int[] { -193, -1, 0, 65, 192 }) {
                    for (String name : new String[] { "node", "context" }) {
                        Object sample = query(placement, name, sampler, x, z);
                        for (var component : sample.getClass().getRecordComponents()) {
                            var accessor = component.getAccessor();
                            accessor.setAccessible(true);
                            double value = (double) accessor.invoke(sample);
                            update(digest, Long.toHexString(Double.doubleToRawLongBits(value)));
                        }
                    }

                    update(digest, Boolean.toString(placement.suitable(sampler, x, z)));
                }
            }
        }

        for (boolean competition : new boolean[] { false, true }) {
            var definitions = definitions(competition, "[]");
            for (var sampler : new Climate.Sampler[] { first, second }) {
                for (int x : new int[] { -65, 0, 4096 }) {
                    for (String mode : new String[] { "wetland", "ocean", "tropical", "mixed" }) {
                        var trace = new PlacementTrace(x, -x);
                        var fixture = new Neighbours(mode);
                        placement = new WetlandPlacement(definitions, trace);
                        var original = new BiomeChoice("swamp", "W", "input");
                        var result = placement.apply(sampler, x, -x, original, fixture::at);
                        check((result == null) == mode.equals("ocean"), "Neighbour support outcome: " + mode);
                        update(digest, trace.finish(result).toString());
                        update(digest, fixture.calls.toString());
                        int calls = fixture.calls.size();
                        check(placement.apply(sampler, x, -x, original, fixture::at) == result,
                            "Warm result includes cached null rejection");
                        check(fixture.calls.size() == calls, "Warm columns skip neighbour callbacks");
                        placement.apply(sampler, x, -x, new BiomeChoice("swamp", "W", "changed"), fixture::at);
                        check(fixture.calls.size() == calls + 9, "Full incoming choice guards the column cache");
                    }
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "e72acd05578c6c4dd5afbf6f72a35224267dbcf993111837a61feeec6f62f43f"),
            "Exact wetland samples, choices, support traces and callback order");
        lazySuitability(first);
        samplingOrder(first);
        cacheLifetime(first, second);
        variantContinuity(first);
    }

    private static void variantContinuity(Climate.Sampler sampler) throws Exception {

        var documents = PlacementDefinitions.baseline().documents();
        var group = documents.get(new DefinitionKey("rtg:placement", "rtg:wetland_hosts"))
            .getAsJsonArray("groups").get(0).getAsJsonObject();

        // Enable competition without changing the two deterministic host candidates in these fixtures.
        group.add("alternatives", JsonParser.parseString("""
            [{"biome":"minecraft:forest","family":"U","weight":1,
              "when":[{"signal":"temperature","operator":"gt","value":2}]}]
            """));
        var definitions = PlacementDefinitions.compile(new View(documents));
        var digest = MessageDigest.getInstance("SHA-256");
        for (String mode : new String[] { "centre", "promotion", "strip", "insufficient", "boundary", "tie" }) {
            Context[] contexts = new Context[9];
            Context cool = new Context(.21, .4, 68, .1, .5, .2);
            Context warm = new Context(.3, .4, 68, .1, .5, .2);
            for (int i = 0; i < contexts.length; i++) {
                contexts[i] = warm;
            }

            contexts[4] = cool;
            if (mode.equals("centre")) {
                contexts[4] = warm;
            }
            else if (mode.equals("boundary")) {
                contexts[4] = new Context(.1, .4, 68, .1, .5, .2);
            }
            else if (mode.equals("strip")) {
                for (int i = 3; i < contexts.length; i++) {
                    if (i != 4) {
                        contexts[i] = null;
                    }
                }
            }
            else if (mode.equals("insufficient")) {
                for (int i = 2; i < contexts.length; i++) {
                    contexts[i] = cool;
                }
            }
            else if (mode.equals("tie")) {
                contexts = new Context[] { warm, warm, null, warm, cool, null, null, cool, cool };
            }

            var trace = new PlacementTrace(-1, 65);
            var placement = new WetlandPlacement(definitions, trace);
            var variants = (WetlandVariants) field(placement, "variants");
            var centre = variants.select(sampler, -1, 65, contexts[4], 9);
            var result = variants.coherentVariant(sampler, -1, 65, 9, contexts, centre);
            String expected = switch (mode) {
                case "centre", "promotion", "tie" -> "mangrove_swamp";
                default -> "swamp";
            };
            check(result.runtimeBiome().equals(expected), "Variant continuity: " + mode);
            update(digest, trace.finish(new BiomeChoice(result.runtimeBiome(), result.family(), mode)).toString());
        }

        var boundary = WetlandVariants.class.getDeclaredMethod("boundaryContext", Context.class, Context.class);
        boundary.setAccessible(true);
        Context centre = new Context(.2, .3, 68, .1, .5, .2);
        for (double difference : new double[] { -100, -.01, 0, .01, 100 }) {
            Context interior = new Context(.2 + difference, .3 + difference, 68 + difference,
                .1 + difference, .5 + difference, .2 + difference);
            Context result = (Context) boundary.invoke(null, centre, interior);
            for (var component : Context.class.getRecordComponents()) {
                double value = (double) component.getAccessor().invoke(result);
                update(digest, Long.toHexString(Double.doubleToRawLongBits(value)));
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "2d7b52c6f1f4918d82de3371ad35b295ea9c5b25918fb0d41f82c6977cd70676"),
            "Exact variant continuity decisions, trace events and boundary values");
    }

    private static void lazySuitability(Climate.Sampler source) throws Exception {

        for (double height : new double[] { 57, 78 }) {
            var calls = new ArrayList<String>();
            var sampler = probeSampler(source, height, calls);
            var placement = new WetlandPlacement();
            check(!placement.suitable(sampler, 0, 0), "Local height rejects unsuitable land");
            check(calls.equals(List.of("depth:0:0")), "Height is read once before all regional/climate sampling");
            Object owner = localCache(placement);
            check(field(owner, "sampler") == null && nodes(owner).isEmpty(),
                "Height rejection does not bind or populate the regional cache");
        }

        var calls = new ArrayList<String>();
        var sampler = probeSampler(source, 68, calls);
        var placement = new WetlandPlacement(definitions(false, """
            [{"signal":"local_height","operator":"ge","value":58},
             {"signal":"local_height","operator":"le","value":77},
             {"signal":"local_temperature","operator":"ge","value":-2},
             {"signal":"local_temperature","operator":"le","value":2},
             {"signal":"local_humidity","operator":"ge","value":-2},
             {"signal":"local_humidity","operator":"le","value":2}]
            """), null);
        check(placement.suitable(sampler, 0, 0), "Local-only suitability succeeds");
        check(calls.equals(List.of("depth:0:0", "temperature:0:0", "temperature:0:0",
            "humidity:0:0", "humidity:0:0")), "Only height is memoized within local suitability");
        check(field(localCache(placement), "sampler") == null, "Local-only checks never bind regional cache");
    }

    private static Climate.Sampler probeSampler(Climate.Sampler source, double height, List<String> calls) {

        return new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            new Probe("humidity", source.humidity(), calls), source.continentalness(), source.erosion(),
            new Probe("depth", DensityFunctions.constant((height - 128) / 128), calls), source.weirdness(), List.of());
    }

    private static void samplingOrder(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            new Probe("humidity", source.humidity(), calls),
            new Probe("continentality", source.continentalness(), calls),
            new Probe("erosion", source.erosion(), calls), new Probe("depth", source.depth(), calls),
            source.weirdness(), List.of());
        var placement = new WetlandPlacement();
        query(placement, "node", sampler, -17, 33);
        var expected = new ArrayList<String>();
        expected.add("depth:-17:33");
        for (int[] point : new int[][] { { -17, 33 }, { -81, 33 }, { 47, 33 }, { -17, -31 }, { -17, 97 } }) {
            for (String name : new String[] { "continentality", "erosion", "temperature", "humidity" }) {
                expected.add(name + ":" + point[0] + ":" + point[1]);
            }

            if (point[0] != -17 || point[1] != 33) {
                expected.add("depth:" + point[0] + ":" + point[1]);
            }
        }

        check(calls.equals(expected), "Wetland regional sampling order and centre height reuse");
        calls.clear();
        query(placement, "node", sampler, -17, 33);
        check(calls.isEmpty(), "Node hit performs no sampling");
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new WetlandPlacement();
        Object sample = query(placement, "node", first, 0, 0);
        Object owner = localCache(placement);
        var nodes = nodes(owner);
        for (long key = 1; key < 4096; key++) {
            nodes.put(key, sample);
        }

        check(query(placement, "node", first, 0, 0) == sample && nodes.size() == 4096,
            "Node hit at capacity retains cache");
        query(placement, "node", first, 8192, 0);
        check(nodes.size() == 1, "Node miss at capacity clears cache");
        var original = new BiomeChoice("swamp", "W", "input");
        placement.apply(first, 0, 0, original, WetlandPlacementTest::ocean);
        var columns = map(owner, "columns");
        Object saved = columns.get(0L);
        for (long key = 1; columns.size() < 8192; key++) {
            columns.put(key, saved);
        }

        check(placement.apply(first, 0, 0, original, WetlandPlacementTest::unexpected) == null
            && columns.size() == 8192, "Cached null hit at capacity retains cache");
        placement.apply(first, 0, 0, new BiomeChoice("swamp", "W", "changed"), WetlandPlacementTest::ocean);
        check(columns.size() == 1, "Changed input recomputes and clears a full column cache");
        placement.apply(second, 0, 0, ocean(0, 0), WetlandPlacementTest::unexpected);
        check(field(owner, "sampler") == first, "Ineligible input does not switch sampler");
        query(placement, "node", second, -17, 33);
        check(columns.isEmpty() && nodes.size() == 1, "Sampling switches reset columns and regional nodes together");
        check(query(placement, "context", first, -17, 33)
            .equals(query(new WetlandPlacement(), "context", first, -17, 33)), "Returning sampler matches fresh context");
        check(localCache(new WetlandPlacement()) != owner, "Instances have separate caches");
        Object[] worker = new Object[1];
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {

                try {
                    worker[0] = localCache(placement);
                }
                catch (Exception exception) {
                    worker[0] = exception;
                }
            }
        });
        thread.start();
        thread.join();
        check(worker[0] != null && worker[0] != owner && !(worker[0] instanceof Exception),
            "Threads have separate caches");
    }

    private static final class Neighbours {

        private final String mode;
        private final List<String> calls = new ArrayList<>();

        private Neighbours(String mode) {

            this.mode = mode;
        }

        private BiomeChoice at(Integer x, Integer z) {

            int index = calls.size() % 9;
            calls.add(x + ":" + z);
            String biome = switch (mode) {
                case "ocean" -> "ocean";
                case "tropical" -> "jungle";
                case "mixed" -> index < 2 ? "ocean" : "swamp";
                default -> "swamp";
            };
            return new BiomeChoice(biome, "W", "neighbour");
        }
    }

    private static PlacementDefinitions definitions(boolean competition, String suitability) {

        var documents = PlacementDefinitions.baseline().documents();
        documents.get(new DefinitionKey("rtg:placement", "rtg:wetland_suitability"))
            .add("when", JsonParser.parseString(suitability));
        if (competition) {
            var hosts = documents.get(new DefinitionKey("rtg:placement", "rtg:wetland_hosts"));
            var group = hosts.getAsJsonArray("groups").get(0).getAsJsonObject();
            group.add("candidates", JsonParser.parseString("""
                [{"biome":"minecraft:swamp","family":"W","priority":0,"when":[]}]
                """));
            group.add("alternatives", JsonParser.parseString("""
                [{"biome":"minecraft:mangrove_swamp","family":"W","weight":1,"when":[]}]
                """));
        }

        return PlacementDefinitions.compile(new View(documents));
    }

    private record View(Map<DefinitionKey, JsonObject> documents) implements DefinitionView {

        public Set<DefinitionKey> keys() {

            return documents.keySet();
        }

        public JsonObject document(DefinitionKey key) {

            return documents.get(key).deepCopy();
        }
    }

    private static BiomeChoice ocean(Integer x, Integer z) {

        return new BiomeChoice("ocean", "O", "ineligible");
    }

    private static BiomeChoice unexpected(Integer x, Integer z) {

        throw new AssertionError("Unexpected neighbour lookup");
    }

    private static Object query(WetlandPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        if (name.equals("node")) {
            var reset = WetlandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            reset.setAccessible(true);
            Object owner = reset.invoke(placement, sampler);
            var terrain = (WetlandTerrainQueries.Cache) field(owner, "terrain");
            return WetlandTerrainQueries.node(terrain, sampler, x, z);
        }

        Method method = WetlandPlacement.class.getDeclaredMethod(name, Climate.Sampler.class, int.class, int.class);
        method.setAccessible(true);
        return method.invoke(placement, sampler, x, z);
    }

    private static Object localCache(WetlandPlacement placement) throws Exception {

        return ((ThreadLocal<?>) field(placement, "local")).get();
    }

    private static Map<Long, Object> nodes(Object cache) throws Exception {

        return map(field(cache, "terrain"), "nodes");
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Object> map(Object owner, String name) throws Exception {

        return (Map<Long, Object>) field(owner, name);
    }

    private static Object field(Object owner, String name) throws Exception {

        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void update(MessageDigest digest, String value) {

        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
    }

    private record Probe(String name, DensityFunction source, List<String> calls)
        implements DensityFunction.SimpleFunction {

        public double compute(FunctionContext context) {

            check(context.blockY() == 128, "Fixed sampling height");
            calls.add(name + ":" + context.blockX() + ":" + context.blockZ());
            return source.compute(context);
        }

        public double minValue() {

            return source.minValue();
        }

        public double maxValue() {

            return source.maxValue();
        }

        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test probe is not serializable");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
