package com.whichonespink.rtg.biome.placement.woodland;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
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
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.biome.placement.maritime.CoastalDefinition;

/**
 * Checks woodland host selection and continuity with baseline and competing catalogues.
 *
 * <p>Fixed samplers and coordinate fixtures protect regional samples, interpolated contexts and
 * final choices. Assertions verify that regional keys are used only where competition needs them,
 * and that warm results skip neighbour callbacks. Further checks cover sampling order and cache
 * lifetimes.</p>
 */
public final class WoodlandPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (var definitions : new PlacementDefinitions[]{PlacementDefinitions.baseline(), competition()}) {
            var placement = new WoodlandPlacement(definitions);
            boolean competition = definitions.definition("woodland_hosts", PlacementCatalogue.class).hasCompetition();
            for (var sampler : new Climate.Sampler[]{first, second, first}) {
                for (int x : new int[]{-257, -129, -128, -1, 0, 1, 127, 128, 257}) {
                    for (int z : new int[]{-193, -1, 0, 65, 192}) {
                        for (String method : new String[]{"node", "context"}) {
                            Object sample = query(placement, method, sampler, x, z);
                            for (var component : sample.getClass().getRecordComponents()) {
                                Method accessor = component.getAccessor();
                                accessor.setAccessible(true);
                                Object value = accessor.invoke(sample);
                                if (value instanceof Double number) {
                                    update(digest, Long.toHexString(Double.doubleToRawLongBits(number)));
                                }
                                else {
                                    update(digest, value.toString());
                                    if (!competition || method.equals("node")) {
                                        check(value.equals(0L), "Region keys only belong to competing interpolated contexts");
                                    }
                                }
                            }
                        }

                        update(digest, query(placement, "regionalHost", sampler, x, z).toString());
                        update(digest, query(placement, "coherentHost", sampler, x, z).toString());
                        var result = placement.apply(sampler, x, z, original(x, z), WoodlandPlacementTest::original);
                        update(digest, result.toString());
                        check(result == placement.apply(sampler, x, z, original(x, z), WoodlandPlacementTest::unexpected),
                            "Warm column reuses its result without callbacks");
                    }
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "f450061d23492a56504314b9a8a9a8982682e269d426bf70184eabcd71474c38"),
            "Exact woodland samples, region keys, host decisions and final choices");
        samplingOrder(first);
        cacheLifetime(first, second);
    }

    private static void samplingOrder(Climate.Sampler source) throws Exception {

        var calls = new ArrayList<String>();
        var sampler = new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
            new Probe("humidity", source.humidity(), calls), source.continentalness(), source.erosion(),
            new Probe("depth", source.depth(), calls), source.weirdness(), List.of());
        var placement = new WoodlandPlacement();
        query(placement, "node", sampler, -17, 33);
        var expected = new ArrayList<String>();
        for (int[] point : new int[][]{{-17, 33}, {-113, 33}, {79, 33}, {-17, -63}, {-17, 129}}) {
            expected.add("temperature:" + point[0] + ":" + point[1]);
            expected.add("humidity:" + point[0] + ":" + point[1]);
        }

        expected.addAll(List.of("depth:47:33", "depth:-81:33", "depth:-17:97", "depth:-17:-31"));
        check(calls.equals(expected), "Climate and terrain sampling order");
        calls.clear();
        query(placement, "node", sampler, -17, 33);
        check(calls.isEmpty(), "Node hit performs no sampling");
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new WoodlandPlacement(competition());
        Object owner = cache(placement, first);
        Object sample = query(placement, "node", first, 0, 0);
        var nodes = nodes(owner);
        for (long key = 1; key < 4096; key++) {
            nodes.put(key, sample);
        }

        check(query(placement, "node", first, 0, 0) == sample && nodes.size() == 4096,
            "Node hits at capacity retain the cache");
        query(placement, "node", first, 8192, 0);
        check(nodes.size() == 1, "Node miss at capacity clears the cache");
        var hosts = (String[]) field(owner, "hostValues");
        var keys = (long[]) field(owner, "hostKeys");
        String firstHost = query(placement, "regionalHost", first, 0, 0).toString();
        int collision = 1;
        while (((int) RegionalChoice.mix(key(collision, 0)) & 4095) != 0) {
            collision++;
        }

        query(placement, "regionalHost", first, collision, 0);
        check(keys[0] == key(collision, 0), "Colliding host replaces its slot");
        check(firstHost.equals(query(placement, "regionalHost", first, 0, 0)),
            "Collision never returns another coordinate's host");
        check(keys[0] == 0, "Recomputed host restores its key");
        var columns = map(owner, "columns");
        var saved = placement.apply(first, 0, 0, original(0, 0), WoodlandPlacementTest::original);
        for (long key = 1; columns.size() < 8192; key++) {
            columns.put(key, saved);
        }

        check(placement.apply(first, 0, 0, new BiomeChoice("birch_forest", "L", "different input"),
                WoodlandPlacementTest::unexpected) == saved && columns.size() == 8192,
            "Column hit is coordinate-only and does not clear a full cache");
        placement.apply(first, 8192, 0, original(8192, 0), WoodlandPlacementTest::original);
        check(columns.size() == 1, "Column miss at capacity clears the cache");
        var sites = map(field(owner, "enclave"), "sites");
        sites.put(0L, null);
        hosts[0] = "forest";
        var ocean = new BiomeChoice("ocean", "O", "ineligible");
        check(placement.apply(second, 0, 0, ocean, WoodlandPlacementTest::unexpected) == ocean,
            "Ineligible original passes through");
        check(field(owner, "sampler") == first && sites.containsKey(0L),
            "Ineligible call does not reset the sampler");
        cache(placement, second);
        check(nodes.isEmpty() && columns.isEmpty() && sites.isEmpty(), "Sampler reset clears all maps");
        for (String host : hosts) {
            check(host == null, "Sampler reset invalidates all host slots");
        }

        check(query(placement, "context", first, -17, 33)
                .equals(query(new WoodlandPlacement(competition()), "context", first, -17, 33)),
            "Returning to the first sampler matches fresh context");
        check(cache(new WoodlandPlacement(), first) != owner, "Placement instances have separate caches");
        Object[] worker = new Object[1];
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {

                try {
                    worker[0] = cache(placement, first);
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
        var ordinary = new WoodlandPlacement();
        Object ordinaryCache = cache(ordinary, first);
        query(ordinary, "regionalHost", first, 0, 0);
        for (String host : (String[]) field(ordinaryCache, "hostValues")) {
            check(host == null, "Non-competing selection bypasses the host cache");
        }
    }

    private static PlacementDefinitions competition() {

        var documents = PlacementDefinitions.baseline().documents();
        var hosts = documents.get(new DefinitionKey("rtg:placement", "rtg:woodland_hosts"));
        for (var element : hosts.getAsJsonArray("groups")) {
            var group = element.getAsJsonObject();
            var used = new HashSet<String>();
            for (var candidate : group.getAsJsonArray("candidates")) {
                used.add(candidate.getAsJsonObject().get("biome").getAsString());
            }

            for (String biome : new String[]{"minecraft:forest", "minecraft:birch_forest", "minecraft:dark_forest"}) {
                if (!used.contains(biome)) {
                    var alternatives = JsonParser.parseString("""
                        [{"biome":"minecraft:forest","family":"L","weight":1,"when":[]}]
                        """).getAsJsonArray();
                    alternatives.get(0).getAsJsonObject().addProperty("biome", biome);
                    alternatives.get(0).getAsJsonObject().addProperty("family",
                        PlacementDefinitions.baseline().definition("woodland_hosts", PlacementCatalogue.class)
                            .family(biome.substring("minecraft:".length())));
                    group.add("alternatives", alternatives);
                    break;
                }
            }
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

    private static BiomeChoice original(Integer x, Integer z) {

        return new BiomeChoice("forest", "L", "input");
    }

    private static BiomeChoice unexpected(Integer x, Integer z) {

        throw new AssertionError("Unexpected initial-biome callback");
    }

    private static Object query(WoodlandPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        if (name.equals("node")) {
            Object owner = cache(placement, sampler);
            var terrain = (WoodlandTerrainQueries.Cache) field(owner, "terrain");
            var coast = (CoastalDefinition) field(placement, "coast");
            return WoodlandTerrainQueries.node(terrain, sampler, x, z, coast.seaLevel);
        }

        Method method = WoodlandPlacement.class.getDeclaredMethod(name, Climate.Sampler.class, int.class, int.class);
        method.setAccessible(true);
        return method.invoke(placement, sampler, x, z);
    }

    private static Object cache(WoodlandPlacement placement, Climate.Sampler sampler) throws Exception {

        var method = WoodlandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
        method.setAccessible(true);
        return method.invoke(placement, sampler);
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

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void update(MessageDigest digest, String text) {

        digest.update(text.getBytes(StandardCharsets.UTF_8));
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
