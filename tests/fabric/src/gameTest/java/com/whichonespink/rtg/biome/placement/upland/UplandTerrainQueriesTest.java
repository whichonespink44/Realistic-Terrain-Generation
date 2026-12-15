package com.whichonespink.rtg.biome.placement.upland;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Checks the regional and local terrain queries used by upland placement.
 *
 * <p>Coordinates around grid boundaries and alternating samplers exercise interpolation and
 * volcanic-core queries. A digest of raw floating-point bits protects exact sampled values.
 * Recording probes and cache fixtures separately check evaluation order and cache lifetimes.</p>
 */
public final class UplandTerrainQueriesTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        var placement = new UplandPlacement();
        for (var sampler : new Climate.Sampler[] { first, second, first }) {
            for (int x : new int[] { -257, -129, -128, -65, -64, -1, 0, 1, 63, 64, 127, 128, 257 }) {
                for (int z : new int[] { -193, -1, 0, 65, 192 }) {
                    for (String method : new String[] { "node", "context", "shapeNode", "shape" }) {
                        Object sample = sample(placement, method, sampler, x, z);
                        for (var component : sample.getClass().getRecordComponents()) {
                            Method accessor = component.getAccessor();
                            accessor.setAccessible(true);
                            double value = (double) accessor.invoke(sample);
                            digest.update(Long.toHexString(Double.doubleToRawLongBits(value))
                                .getBytes(StandardCharsets.UTF_8));
                            digest.update((byte) '\n');
                        }
                    }

                    digest.update((byte) (placement.volcanicCore(sampler, x, z) ? 1 : 0));
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "19f8d834264856cd484447327c258cf38eafc5e0fdefb4b2baa4bdf2142e689c"),
            "Exact regional, local, interpolated and volcanic results");
        cacheLifetime(first, second);
        samplingOrder(first);
    }

    private static void samplingOrder(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            new Probe("humidity", source.humidity(), calls),
            new Probe("continentality", source.continentalness(), calls),
            new Probe("erosion", source.erosion(), calls), new Probe("depth", source.depth(), calls),
            source.weirdness(), List.of());
        var placement = new UplandPlacement();
        sample(placement, "node", sampler, -17, 33);
        var expected = new ArrayList<String>();
        expected.add("depth:-17:33");
        for (int[] point : new int[][] { { -17, 33 }, { -209, 33 }, { 175, 33 }, { -17, -159 }, { -17, 225 } }) {
            for (String name : new String[] { "continentality", "erosion", "temperature", "humidity", "depth" }) {
                expected.add(name + ":" + point[0] + ":" + point[1]);
            }
        }

        check(calls.equals(expected), "Regional sample order and repeated centre depth");
        calls.clear();
        sample(placement, "node", sampler, -17, 33);
        check(calls.isEmpty(), "Regional cache hit performs no sampling");
        sample(placement, "shapeNode", sampler, -17, 33);
        check(calls.equals(List.of("depth:-17:33", "depth:-81:33", "depth:47:33",
            "depth:-17:-31", "depth:-17:97")), "Shape sample order");
        calls.clear();
        sample(placement, "shapeNode", sampler, -17, 33);
        check(calls.isEmpty(), "Shape cache hit performs no sampling");
        var fresh = new UplandPlacement();
        fresh.volcanicCore(sampler, -17, 33);
        check(calls.equals(expected), "Volcanic qualification samples the exact node without interpolation");
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new UplandPlacement();
        Object owner = cache(placement);
        for (String method : new String[] { "node", "shapeNode" }) {
            String mapName = method.equals("node") ? "nodes" : "shapes";
            Object initial = sample(placement, method, first, 0, 0);
            check(initial == sample(placement, method, first, 0, 0), "Sample object reused");
            Map<Long, Object> values = samples(owner, mapName);
            for (long key = 1; key < 4096; key++) {
                values.put(key, initial);
            }

            check(initial == sample(placement, method, first, 0, 0), "Hits at capacity retain cache");
            sample(placement, method, first, 8192, 0);
            check(values.size() == 1 && !values.containsKey(0L), "Miss at capacity clears whole sample cache");
        }

        for (String name : new String[] { "columns", "faces", "regions", "interiors" }) {
            map(owner, name).put(0L, null);
        }

        placement.volcanicCore(second, -17, 33);
        for (String name : new String[] { "columns", "faces", "regions", "interiors" }) {
            check(map(owner, name).isEmpty(), "Volcanic sampler switch clears decision cache " + name);
        }

        check(samples(owner, "nodes").size() == 1 && samples(owner, "shapes").isEmpty(),
            "Volcanic sampler switch clears both sampling caches");
        Object returned = sample(placement, "node", first, -17, 33);
        check(returned.equals(sample(new UplandPlacement(), "node", first, -17, 33)),
            "Switching back to first sampler matches fresh measurements");
        check(cache(new UplandPlacement()) != owner, "Instances own separate caches");
        Object[] workerCache = new Object[1];
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {

                try {
                    workerCache[0] = cache(placement);
                }
                catch (ReflectiveOperationException exception) {
                    workerCache[0] = exception;
                }
            }
        });
        worker.start();
        worker.join();
        check(workerCache[0] != null && workerCache[0] != owner
            && !(workerCache[0] instanceof Exception), "Threads own separate caches");
    }

    private static Object sample(UplandPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        Method reset = UplandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
        reset.setAccessible(true);
        Object owner = reset.invoke(placement, sampler);
        var terrain = (UplandTerrainQueries.Cache) field(owner, "terrain");
        return switch (name) {
            case "node" -> UplandTerrainQueries.node(terrain, sampler, x, z);
            case "context" -> UplandTerrainQueries.context(terrain, sampler, x, z);
            case "shapeNode" -> UplandTerrainQueries.shapeNode(terrain, sampler, x, z);
            case "shape" -> UplandTerrainQueries.shape(terrain, sampler, x, z);
            default -> throw new AssertionError("Unknown query " + name);
        };
    }

    private static Object cache(UplandPlacement placement) throws ReflectiveOperationException {

        return ((ThreadLocal<?>) field(placement, "local")).get();
    }

    private static Map<Long, Object> samples(Object cache, String name) throws ReflectiveOperationException {

        return map(field(cache, "terrain"), name);
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Object> map(Object owner, String name) throws ReflectiveOperationException {

        return (Map<Long, Object>) field(owner, name);
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {

        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private record Probe(String name, DensityFunction source, List<String> calls)
        implements DensityFunction.SimpleFunction {

        public double compute(FunctionContext context) {

            check(context.blockY() == 128, "Sampling height remains fixed");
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
