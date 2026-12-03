package com.whichonespink.rtg.biome.placement.hotdry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Checks hot and dry biome selection, slope support and local refinement.
 *
 * <p>Fixed samplers and neighbour fixtures exercise competing hosts, boundary coordinates and
 * refinement thresholds. Digests protect numeric samples and callback order, while cache checks
 * verify reuse and invalidation when the sampler or incoming choice changes.</p>
 */
public final class HotDryPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        var placement = new HotDryPlacement();
        for (var sampler : new Climate.Sampler[]{first, second, first}) {
            for (int x : new int[]{-257, -129, -128, -33, -32, -1, 0, 1, 31, 32, 127, 128, 4096}) {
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

                    update(digest, Long.toHexString(Double.doubleToRawLongBits(placement.desertSlope(sampler, x, z))));
                }
            }
        }

        for (boolean competition : new boolean[]{false, true}) {
            var definitions = definitions(competition);
            for (var sampler : new Climate.Sampler[]{first, second}) {
                for (int x : new int[]{-129, 0, 4096, 32000}) {
                    for (String biome : new String[]{"desert", "badlands", "wooded_badlands", "savanna", "ocean"}) {
                        for (int support : new int[]{0, 1, 3, 4, 5, 9}) {
                            placement = new HotDryPlacement(definitions);
                            var original = new BiomeChoice(biome, "U", "input");
                            var neighbours = new Neighbours(support);
                            var result = placement.apply(sampler, x, -x, original, neighbours::at);
                            update(digest, String.valueOf(result));
                            update(digest, neighbours.calls.toString());
                            int calls = neighbours.calls.size();
                            check(placement.apply(sampler, x, -x, original, neighbours::at) == result,
                                "Cached hot/dry results reuse the original choice object");
                            check(neighbours.calls.size() == calls, "Cached results skip callbacks");
                            if (calls > 0) {
                                placement.apply(sampler, x, -x, new BiomeChoice(biome, "U", "changed"),
                                    neighbours::at);
                                check(neighbours.calls.size() > calls, "Cache compares the full original choice");
                            }
                        }
                    }
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "a91a2267b93cb724a8b84a04b6ac0bbc1ff7c6379362a580b72add9ee031a98a"),
            "Exact hot/dry samples, choices and callback order");
        refinement(first);
        cacheLifetime(first, second);
    }

    private static void refinement(Climate.Sampler sampler) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (String biome : new String[]{"desert", "eroded_badlands", "savanna"}) {
            for (double slope : new double[]{.48, Math.nextUp(.48), .8}) {
                for (int support : new int[]{0, 8, 9, 12, 13, 25}) {
                    var placement = new HotDryPlacement();
                    Object sample = query(placement, "node", sampler, 0, 0);
                    var constructor = sample.getClass().getDeclaredConstructors()[0];
                    constructor.setAccessible(true);

                    // Strong mesa influence with a low, dry surface selects ordinary badlands.
                    Object context = constructor.newInstance(.6, -.2, 90., .1, .8, .1, .1);
                    Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
                    var nodes = nodes(cache);
                    for (int x = -256; x <= 256; x += 128) {
                        for (int z = -256; z <= 256; z += 128) {
                            nodes.put(((long) x << 32) ^ (z & 0xffffffffL), context);
                        }
                    }

                    var slopes = slopes(cache);
                    for (int x : new int[]{0, 32}) {
                        for (int z : new int[]{0, 32}) {
                            slopes.put(((long) x << 32) ^ (z & 0xffffffffL), slope);
                        }
                    }

                    var neighbours = new RefinementNeighbours(support);
                    var original = new BiomeChoice(biome, "L", "input");
                    var method = HotDryPlacement.class.getDeclaredMethod("refine", Climate.Sampler.class,
                        int.class, int.class, BiomeChoice.class, BiFunction.class);
                    method.setAccessible(true);
                    BiFunction<Integer, Integer, BiomeChoice> callback = neighbours::at;
                    var result = (BiomeChoice) method.invoke(placement, sampler, 0, 0, original, callback);
                    if (biome.equals("savanna") || biome.equals("desert") && slope == .48) {
                        check(result == original && neighbours.calls.isEmpty(), "Refinement keeps unaffected hosts");
                    }
                    else {
                        check(neighbours.calls.size() == 25, "Refinement visits the full 5x5 neighbourhood");
                    }

                    if (biome.equals("eroded_badlands")) {
                        String expected = support >= 13 ? "badlands" : "eroded_badlands";
                        check(result.biome().equals(expected), "Badlands replacement needs thirteen votes");
                    }

                    update(digest, result.toString());
                    update(digest, neighbours.calls.toString());
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "0e383073454dd004cb21b134ea306e1c3c6e8329592e3497cbec7b47ed561fcb"),
            "Exact refinement choices, slope threshold and callback order");
    }

    private static final class RefinementNeighbours {

        final int support;
        final ArrayList<String> calls = new ArrayList<>();

        RefinementNeighbours(int support) {

            this.support = support;
        }

        BiomeChoice at(Integer x, Integer z) {

            int index = calls.size();
            calls.add(x + ":" + z);
            if (index < support) {
                return new BiomeChoice("desert", "L", "neighbour");
            }

            return ocean(x, z);
        }
    }

    private static Map<Long, Object> slopes(Object cache) throws Exception {

        return map(field(cache, "terrain"), "slopes");
    }

    private static void cacheLifetime(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new HotDryPlacement();
        Object sample = query(placement, "node", first, 0, 0);
        Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
        var nodes = nodes(cache);
        var columns = map(cache, "columns");
        var slopes = slopes(cache);
        placement.desertSlope(first, 0, 0);
        Object slope = slopes.get(0L);
        for (long key = 1; slopes.size() < 8192; key++) {
            slopes.put(key, slope);
        }

        placement.desertSlope(first, 0, 0);
        check(slopes.size() == 8192, "Slope cache does not clear on hits at capacity");
        placement.desertSlope(first, 96, 96);
        check(slopes.size() == 4, "Slope cache clears on a miss at capacity");
        check(query(placement, "node", first, 0, 0) == sample, "Node cache reuses the sample");
        for (long key = 1; key < 4096; key++) {
            nodes.put(key, sample);
        }

        check(query(placement, "node", first, 0, 0) == sample && nodes.size() == 4096,
            "Node cache does not clear on a hit at capacity");
        query(placement, "node", first, 1, 0);
        check(nodes.size() == 1, "Node cache clears on a miss at capacity");
        var original = new BiomeChoice("desert", "L", "input");
        placement.apply(first, 0, 0, original, HotDryPlacementTest::ocean);
        Object saved = columns.get(0L);
        for (long key = 1; key < 8192; key++) {
            columns.put(key, saved);
        }

        placement.apply(first, 0, 0, original, HotDryPlacementTest::unexpected);
        check(columns.size() == 8192, "Column cache does not clear on a hit at capacity");
        placement.apply(first, 1, 0, original, HotDryPlacementTest::ocean);
        check(columns.size() == 1, "Column cache clears on a miss at capacity");
        placement.apply(second, 0, 0, ocean(0, 0), HotDryPlacementTest::unexpected);
        check(field(cache, "sampler") == first, "Ineligible input does not reset the sampler");
        query(placement, "node", second, 0, 0);
        check(nodes.size() == 1 && slopes.isEmpty() && columns.isEmpty() && field(cache, "sampler") == second,
            "Sampler changes clear all three caches together");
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
                return new BiomeChoice("desert", "L", "neighbour");
            }

            return ocean(x, z);
        }
    }

    private static PlacementDefinitions definitions(boolean competition) {

        var documents = PlacementDefinitions.baseline().documents();
        if (competition) {
            var group = documents.get(new DefinitionKey("rtg:placement", "rtg:hot_dry_hosts"))
                .getAsJsonArray("groups").get(0).getAsJsonObject();
            group.add("alternatives", JsonParser.parseString("""
                [{"biome":"minecraft:plains","family":"L","weight":1,"when":[]}]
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

    private static Object query(HotDryPlacement placement, String name, Climate.Sampler sampler, int x, int z)
        throws Exception {

        if (name.equals("node")) {
            var reset = HotDryPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            reset.setAccessible(true);
            Object owner = reset.invoke(placement, sampler);
            var terrain = (HotDryTerrainQueries.Cache) field(owner, "terrain");
            return HotDryTerrainQueries.node(terrain, sampler, x, z);
        }

        var method = HotDryPlacement.class.getDeclaredMethod(name, Climate.Sampler.class, int.class, int.class);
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

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
