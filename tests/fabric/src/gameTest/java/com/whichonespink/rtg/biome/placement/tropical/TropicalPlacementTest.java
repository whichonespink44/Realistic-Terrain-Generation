package com.whichonespink.rtg.biome.placement.tropical;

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

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Checks tropical host selection and neighbour-supported expansion.
 *
 * <p>Sampler and neighbour fixtures protect numeric samples, choices and callback order with
 * fixed digests. Targeted checks cover lazy expansion, sampling order and cached rejections,
 * including invalidation when the sampler or incoming choice changes.</p>
 */
public final class TropicalPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        var placement = new TropicalPlacement();
        for (var sampler : new Climate.Sampler[]{first, second, first}) {
            for (int x : new int[]{-257, -129, -128, -1, 0, 1, 127, 128, 4096}) {
                for (int z : new int[]{-193, -1, 0, 65, 192}) {
                    for (String name : new String[]{"node", "context"}) {
                        Object sample = query(placement, name, sampler, x, z);
                        for (var component : sample.getClass().getRecordComponents()) {
                            var accessor = component.getAccessor();
                            accessor.setAccessible(true);
                            double value = (double) accessor.invoke(sample);
                            update(digest, Long.toHexString(Double.doubleToRawLongBits(value)));
                        }
                    }
                }
            }
        }

        for (boolean competition : new boolean[]{false, true}) {
            var definitions = definitions(competition);
            for (var sampler : new Climate.Sampler[]{first, second}) {
                for (int x : new int[]{-129, 0, 4096, 32000}) {
                    for (String biome : new String[]{"jungle", "bamboo_jungle", "windswept_hills", "ocean"}) {
                        for (int support : new int[]{0, 1, 3, 4, 5, 9}) {
                            placement = new TropicalPlacement(definitions);
                            var original = new BiomeChoice(biome, "U", "input");
                            var neighbours = new Neighbours(support);
                            var result = placement.apply(sampler, x, -x, original, neighbours::at);
                            update(digest, String.valueOf(result));
                            update(digest, neighbours.calls.toString());
                            int calls = neighbours.calls.size();
                            check(placement.apply(sampler, x, -x, original, neighbours::at) == result,
                                "Cached tropical results include null rejections");
                            check(neighbours.calls.size() == calls, "Cached results skip callbacks");
                            if (calls > 0) {
                                placement.apply(sampler, x, -x, new BiomeChoice(biome, "U", "changed"),
                                    neighbours::at);
                                check(neighbours.calls.size() == calls + 9, "Cache compares the full original choice");
                            }
                        }
                    }
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
            "786d8d1b25a5ebb05aa7980f2942aee4545419cc2186d36b27120677efb16bcd"), "Exact tropical samples, choices and callback order");
        samplingOrder(first);
        lazyExpansion(first);
        cacheLifetime(first, second);
    }

    private static void samplingOrder(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = probeSampler(source, calls);
        var placement = new TropicalPlacement();
        query(placement, "node", sampler, -17, 33);
        var expected = new ArrayList<String>();
        expected.add("depth:-17:33");
        for (int[] point : new int[][]{{-17, 33}, {-145, 33}, {111, 33}, {-17, -95}, {-17, 161}}) {
            expected.add("temperature:" + point[0] + ":" + point[1]);
            expected.add("humidity:" + point[0] + ":" + point[1]);
            if (point[0] != -17 || point[1] != 33) {
                expected.add("depth:" + point[0] + ":" + point[1]);
            }
        }

        check(calls.equals(expected), "Regional sampling order and centre height reuse");
        calls.clear();
        query(placement, "node", sampler, -17, 33);
        check(calls.isEmpty(), "Node hits perform no sampling");
    }

    private static Climate.Sampler probeSampler(Climate.Sampler source, List<String> calls) {

        return new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            new Probe("humidity", source.humidity(), calls), source.continentalness(), source.erosion(),
            new Probe("depth", source.depth(), calls), source.weirdness(), List.of());
    }

    private static void lazyExpansion(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = probeSampler(source, calls);
        var documents = PlacementDefinitions.baseline().documents();
        var expansion = documents.get(new DefinitionKey("rtg:placement", "rtg:tropical_expansion"));
        expansion.add("when", JsonParser.parseString("""
            [{"signal":"local_temperature","operator":"gt","value":-2},
             {"signal":"local_temperature","operator":"lt","value":2},
             {"signal":"local_humidity","operator":"gt","value":-2}]
            """));
        var placement = new TropicalPlacement(PlacementDefinitions.compile(new View(documents)));
        query(placement, "context", sampler, 0, 0);
        calls.clear();
        candidate(placement, sampler, "jungle");
        check(calls.isEmpty(), "Existing tropical biomes skip expansion checks");
        candidate(placement, sampler, "windswept_hills");
        check(calls.equals(List.of("temperature:0:0", "temperature:0:0", "humidity:0:0")),
            "Local expansion queries stay lazy, ordered and uncached");
        expansion.add("when", JsonParser.parseString("""
            [{"signal":"temperature","operator":"gt","value":2},
             {"signal":"local_temperature","operator":"gt","value":-2}]
            """));
        placement = new TropicalPlacement(PlacementDefinitions.compile(new View(documents)));
        query(placement, "context", sampler, 0, 0);
        calls.clear();
        check(candidate(placement, sampler, "windswept_hills") == null && calls.isEmpty(),
            "Regional rejection skips local climate sampling");
    }

    private static Object candidate(TropicalPlacement placement, Climate.Sampler sampler, String biome)
        throws Exception {

        var method = TropicalPlacement.class.getDeclaredMethod("candidate", Climate.Sampler.class,
            int.class, int.class, BiomeChoice.class);
        method.setAccessible(true);
        return method.invoke(placement, sampler, 0, 0, new BiomeChoice(biome, "U", "input"));
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new TropicalPlacement();
        Object sample = query(placement, "node", first, 0, 0);
        Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
        var nodes = nodes(cache);
        var columns = map(cache, "columns");
        check(query(placement, "node", first, 0, 0) == sample, "Node cache reuses the sample");
        for (long key = 1; key < 4096; key++) {
            nodes.put(key, sample);
        }

        check(query(placement, "node", first, 0, 0) == sample && nodes.size() == 4096,
            "Node cache does not clear on a hit at capacity");
        query(placement, "node", first, 1, 0);
        check(nodes.size() == 1, "Node cache clears on a miss at capacity");
        var original = new BiomeChoice("jungle", "U", "input");
        placement.apply(first, 0, 0, original, TropicalPlacementTest::ocean);
        Object saved = columns.get(0L);
        for (long key = 1; key < 8192; key++) {
            columns.put(key, saved);
        }

        placement.apply(first, 0, 0, original, TropicalPlacementTest::unexpected);
        check(columns.size() == 8192, "Column cache does not clear on a hit at capacity");
        placement.apply(first, 1, 0, original, TropicalPlacementTest::ocean);
        check(columns.size() == 1, "Column cache clears on a miss at capacity");
        placement.apply(second, 0, 0, ocean(0, 0), TropicalPlacementTest::unexpected);
        check(field(cache, "sampler") == first, "Ineligible input does not reset the sampler");
        query(placement, "node", second, 0, 0);
        check(nodes.size() == 1 && columns.isEmpty() && field(cache, "sampler") == second,
            "Sampler changes clear both caches together");
        Object[] workerCache = new Object[1];
        var worker = new Thread(new Runnable() {

            public void run() {

                try {
                    workerCache[0] = ((ThreadLocal<?>) field(placement, "local")).get();
                }
                catch (Exception exception) {
                    throw new AssertionError(exception);
                }
            }
        });
        worker.start();
        worker.join();
        check(workerCache[0] != null && workerCache[0] != cache, "Caches belong to each thread");
    }

    private static final class Neighbours {

        final int support;
        final ArrayList<String> calls = new ArrayList<>();

        Neighbours(int support) {

            this.support = support;
        }

        BiomeChoice at(Integer x, Integer z) {

            int index = calls.size() % 9;
            calls.add(x + ":" + z);
            if (index < support) {
                return new BiomeChoice("jungle", "U", "neighbour");
            }

            return ocean(x, z);
        }
    }

    private static PlacementDefinitions definitions(boolean competition) {

        var documents = PlacementDefinitions.baseline().documents();
        if (competition) {
            var group = documents.get(new DefinitionKey("rtg:placement", "rtg:tropical_hosts"))
                .getAsJsonArray("groups").get(0).getAsJsonObject();
            group.add("candidates", JsonParser.parseString("""
                [{"biome":"minecraft:jungle","family":"U","priority":0,"when":[]}]
                """));
            group.add("alternatives", JsonParser.parseString("""
                [{"biome":"minecraft:bamboo_jungle","family":"U","weight":1,"when":[]}]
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

        throw new AssertionError("Unexpected neighbour callback");
    }

    private static Object query(TropicalPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        if (name.equals("node")) {
            var reset = TropicalPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            reset.setAccessible(true);
            Object owner = reset.invoke(placement, sampler);
            var terrain = (TropicalTerrainQueries.Cache) field(owner, "terrain");
            return TropicalTerrainQueries.node(terrain, sampler, x, z);
        }

        var method = TropicalPlacement.class.getDeclaredMethod(name, Climate.Sampler.class, int.class, int.class);
        method.setAccessible(true);
        return method.invoke(placement, sampler, x, z);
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
