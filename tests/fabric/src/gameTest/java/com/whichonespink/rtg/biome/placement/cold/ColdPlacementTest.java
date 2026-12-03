package com.whichonespink.rtg.biome.placement.cold;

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
 * Checks freezing, snowy support and cold-biome refinement.
 *
 * <p>Fixed samplers and controlled neighbours protect sampled values, choices and callback order
 * through a recorded digest. Additional fixtures cover lazy local sampling and cache lifetimes,
 * including reuse of snowy-support results without another neighbour query.</p>
 */
public final class ColdPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        var placement = new ColdPlacement();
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

                    update(digest, Boolean.toString(placement.frozen(sampler, x, z)));
                    double ice = (double) query(placement, "iceSupport", sampler, x, z);
                    update(digest, Long.toHexString(Double.doubleToRawLongBits(ice)));
                }
            }
        }

        for (boolean forcedSupport : new boolean[]{false, true}) {
            var definitions = definitions(forcedSupport);
            for (var sampler : new Climate.Sampler[]{first, second}) {
                for (int x : new int[]{-129, 0, 4096}) {
                    for (String biome : new String[]{"ice_spikes", "snowy_plains", "river", "frozen_river", "ocean"}) {
                        for (String host : new String[]{"snowy_plains", "river", "frozen_ocean", "mixed"}) {
                            placement = new ColdPlacement(definitions);
                            var neighbours = new Neighbours(host);
                            var original = new BiomeChoice(biome, "L", "input");
                            var result = placement.apply(sampler, x, -x, original, neighbours::at);
                            update(digest, result.toString());
                            update(digest, neighbours.calls.toString());
                            update(digest, Boolean.toString(result == original));
                            double support = placement.snowySupport(sampler, x, -x, neighbours::at);
                            update(digest, Long.toHexString(Double.doubleToRawLongBits(support)));
                            update(digest, neighbours.calls.toString());
                            check(placement.snowySupport(sampler, x, -x, ColdPlacementTest::unexpected) == support,
                                "Warm snowy support skips neighbour callbacks");
                        }
                    }
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "4781275117cc6453d54a4cb7d368620c063db7e986db62dfa90296a3d34250fb"),
            "Exact cold samples, freezing, support, choices and callback order");
        cacheLifetime(first, second);
        lazySampling(first);
    }

    private static void lazySampling(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            source.humidity(), source.continentalness(), source.erosion(),
            new Probe("depth", source.depth(), calls), source.weirdness(), List.of());
        var documents = PlacementDefinitions.baseline().documents();
        var freezing = documents.get(new DefinitionKey("rtg:placement", "rtg:cold_freezing"));
        freezing.add("when", JsonParser.parseString("""
            [{"signal":"temperature","operator":"gt","value":999},
             {"signal":"local_temperature","operator":"gt","value":-999}]
            """));
        var placement = new ColdPlacement(PlacementDefinitions.compile(new View(documents)));
        query(placement, "context", sampler, 0, 0);
        calls.clear();
        check(!placement.frozen(sampler, 0, 0) && calls.isEmpty(),
            "Regional rejection avoids local freezing samples");
        freezing.add("when", JsonParser.parseString("""
            [{"signal":"local_temperature","operator":"gt","value":-999},
             {"signal":"local_temperature","operator":"lt","value":999}]
            """));
        var site = documents.get(new DefinitionKey("rtg:placement", "rtg:cold_ice_site"));
        site.add("when", JsonParser.parseString("""
            [{"signal":"local_height","operator":"gt","value":-9999},
             {"signal":"local_height","operator":"lt","value":9999}]
            """));
        placement = new ColdPlacement(PlacementDefinitions.compile(new View(documents)));
        query(placement, "context", sampler, 0, 0);
        calls.clear();
        check(placement.frozen(sampler, 0, 0), "Repeated local freezing checks succeed");
        check(calls.equals(List.of("temperature:0:0", "temperature:0:0")),
            "Local freezing samples are not memoized");
        calls.clear();
        query(placement, "iceNode", sampler, 0, 0);
        var expected = new ArrayList<String>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = dx * 96;
                int z = dz * 96;
                expected.add("depth:" + (x + 64) + ":" + z);
                expected.add("depth:" + (x - 64) + ":" + z);
                expected.add("depth:" + x + ":" + (z + 64));
                expected.add("depth:" + x + ":" + (z - 64));
                expected.add("depth:" + x + ":" + z);
                expected.add("depth:" + x + ":" + z);
            }
        }

        check(calls.equals(expected), "Ice gradients and repeated local heights retain their sampling order");
        calls.clear();
        query(placement, "iceNode", sampler, 0, 0);
        check(calls.isEmpty(), "Warm ice and regional nodes skip sampling");
        Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
        nodes(cache).clear();
        query(placement, "iceNode", sampler, 0, 0);
        check(!calls.isEmpty() && nodes(cache).size() == 1, "Ice hits still refresh missing regional nodes");
    }

    private static PlacementDefinitions definitions(boolean forcedSupport) {

        var documents = PlacementDefinitions.baseline().documents();
        if (forcedSupport) {
            documents.get(new DefinitionKey("rtg:placement", "rtg:cold_ice_site"))
                .add("when", JsonParser.parseString("[]"));
            documents.get(new DefinitionKey("rtg:placement", "rtg:cold_steep_lowland"))
                .add("when", JsonParser.parseString("""
                    [{"signal":"slope","operator":"gt","value":999}]
                    """));
            documents.get(new DefinitionKey("rtg:placement", "rtg:cold_ice_rejection"))
                .add("when", JsonParser.parseString("""
                    [{"signal":"snowy_support","operator":"lt","value":0.95}]
                    """));
        }

        return PlacementDefinitions.compile(new View(documents));
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new ColdPlacement();
        Object sample = query(placement, "node", first, 0, 0);
        Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
        var nodes = nodes(cache);
        var ice = map(cache, "ice");
        var snowy = map(cache, "snowy");
        for (long key = 1; key < 4096; key++) {
            nodes.put(key, sample);
        }

        check(query(placement, "node", first, 0, 0) == sample && nodes.size() == 4096,
            "Regional hit at capacity retains cache");
        query(placement, "node", first, 1, 0);
        check(nodes.size() == 1, "Regional miss at capacity clears cache");
        query(placement, "iceNode", first, 0, 0);
        Object value = ice.get(0L);
        for (long key = 1; key < 2048; key++) {
            ice.put(key, value);
        }

        query(placement, "iceNode", first, 0, 0);
        check(ice.size() == 2048, "Ice hit at capacity retains cache");
        query(placement, "iceNode", first, 1, 0);
        check(ice.size() == 1, "Ice miss at capacity clears cache");
        placement.snowySupport(first, 0, 0, ColdPlacementTest::ocean);
        value = snowy.get(0L);
        for (long key = 1; snowy.size() < 2048; key++) {
            snowy.put(key, value);
        }

        placement.snowySupport(first, 0, 0, ColdPlacementTest::unexpected);
        check(snowy.size() == 2048, "Snowy hit at capacity retains cache");
        placement.snowySupport(first, 512, 512, ColdPlacementTest::ocean);
        check(snowy.size() == 4, "Snowy miss at capacity clears cache");
        placement.apply(second, 0, 0, ocean(0, 0), ColdPlacementTest::unexpected);
        check(field(cache, "sampler") == first, "Ineligible input does not switch sampler");
        query(placement, "node", second, 0, 0);
        check(nodes.size() == 1 && ice.isEmpty() && snowy.isEmpty(), "Sampler switch clears all three caches");
        Object[] workerCache = new Object[1];
        var worker = new Thread(new Runnable() {

            public void run() {

                try {
                    workerCache[0] = ((ThreadLocal<?>) field(placement, "local")).get();
                }
                catch (Exception exception) {
                    workerCache[0] = exception;
                }
            }
        });
        worker.start();
        worker.join();
        check(workerCache[0] != null && workerCache[0] != cache && !(workerCache[0] instanceof Exception),
            "Caches are isolated between threads");
    }

    private static final class Neighbours {

        final String biome;
        final ArrayList<String> calls = new ArrayList<>();

        Neighbours(String biome) {

            this.biome = biome;
        }

        BiomeChoice at(Integer x, Integer z) {

            calls.add(x + ":" + z);
            String selected = biome;
            if (biome.equals("mixed")) {
                selected = switch (calls.size() % 3) {
                    case 0 -> "snowy_plains";
                    case 1 -> "river";
                    default -> "frozen_ocean";
                };
            }

            return new BiomeChoice(selected, "L", "neighbour");
        }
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

    private static Object query(ColdPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        var method = ColdPlacement.class.getDeclaredMethod(name, Climate.Sampler.class, int.class, int.class);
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
