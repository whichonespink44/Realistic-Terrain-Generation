package com.whichonespink.rtg.biome.placement.maritime;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Checks beach variants and connected island ownership.
 *
 * <p>Fixed samplers exercise variant competition and unchanged-choice identity. Synthetic site
 * components test bounded searches, reuse of known owners and oversized-component fallback.
 * Additional checks protect nearest-site ties and sampler-dependent cache lifetimes.</p>
 */
public final class MaritimeVariantsTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (boolean competition : new boolean[] { false, true }) {
            var placement = new MaritimeVariants(definitions(competition));
            for (var sampler : new Climate.Sampler[] { first, second, first }) {
                for (int x : new int[] { -129, -65, -64, -1, 0, 1, 32, 63, 64, 4096 }) {
                    for (int z : new int[] { -193, -1, 0, 65, 192 }) {
                        var original = new BiomeChoice("beach", "C", "input");
                        check(placement.enabledBeach(original) == competition, "Beach competition gate");
                        check(!placement.enabledBeach(new BiomeChoice("snowy_beach", "C", "input")),
                            "Only ordinary beaches enter variant selection");
                        var result = placement.beach(sampler, x, z,
                            TerrainSignals.sample(sampler, x, z), original);
                        update(digest, result.toString());
                        update(digest, Boolean.toString(result == original));
                        original = new BiomeChoice("mushroom_fields", "I", "input");
                        result = placement.islandVariant(sampler, x, z, original);
                        update(digest, result.toString());
                        update(digest, Boolean.toString(result == original));
                    }
                }
            }
        }

        for (int size : new int[] { 1, 3, 512, 513 }) {
            for (boolean known : new boolean[] { false, true }) {
                var calls = new ArrayList<String>();
                var sampler = new Climate.Sampler(new Probe("temperature", first.temperature(), calls),
                    first.humidity(), first.continentalness(), first.erosion(), first.depth(),
                    first.weirdness(), List.of());
                var placement = new MaritimeVariants(definitions(true));
                Object cache = cache(placement, sampler);
                var sites = map(cache, "sites");
                for (int x = -1; x <= size; x++) {
                    for (int z = -1; z <= 1; z++) {
                        sites.put(key(x * 64, z * 64), z == 0 && x >= 0 && x < size);
                    }
                }

                var owners = map(cache, "owners");
                if (known) {
                    owners.put(key(64, 0), "known_owner");
                }

                String result = resolve(placement, cache, 0);
                if (size == 513 && !known) {
                    check(result.equals("mushroom_fields") && calls.isEmpty(),
                        "Oversized components fall back without temperature sampling");
                }

                if (known && size > 1) {
                    check(result.equals("known_owner") && calls.isEmpty(),
                        "Connected ownership is reused without a fresh draw");
                }

                update(digest, result);
                update(digest, calls.toString());
                var ordered = new TreeMap<Long, Object>(owners);
                update(digest, ordered.toString());
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "d91357acc66236dda750fdb10ca437cadb76c37686ae1c5c9eab3fd11823cf25"),
            "Exact maritime choices, identity, component ownership and temperature sampling");
        nearestAndCaches(first, second);
    }

    private static void nearestAndCaches(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new MaritimeVariants(definitions(true));
        Object cache = cache(placement, first);
        var sites = map(cache, "sites");
        var owners = map(cache, "owners");
        for (int x : new int[] { 0, 64 }) {
            for (int z : new int[] { 0, 64 }) {
                sites.put(key(x, z), true);
                owners.put(key(x, z), x + ":" + z);
            }
        }

        check(island(placement, first, 32, 32).equals("0:0"), "Nearest-site ties retain the first grid corner");
        sites.put(0L, false);
        check(island(placement, first, 32, 32).equals("0:64"), "Inactive first corner permits the next equal site");
        sites.clear();
        owners.clear();
        for (int x = -128; x <= 128; x += 64) {
            for (int z = -128; z <= 128; z += 64) {
                sites.put(key(x, z), Math.abs(x) + Math.abs(z) <= 64);
            }
        }

        owners.put(key(0, 64), "north_owner");
        owners.put(key(0, -64), "south_owner");
        check(resolve(placement, cache, 0).equals("north_owner"), "Traversal uses the first connected owner in queue order");
        check(owners.get(key(64, 0)).equals("north_owner") && owners.get(key(0, -64)).equals("north_owner"),
            "Ownership is propagated to discovered sites, including queued sites");
        sites.clear();
        owners.clear();
        for (int x : new int[] { -64, 0 }) {
            for (int z : new int[] { -64, 0 }) {
                sites.put(key(x, z), false);
            }
        }

        check(island(placement, first, -1, -1).equals("mushroom_fields") && owners.isEmpty(),
            "Negative coordinates without sites retain the default");
        for (long key = 100000; sites.size() < 8192; key++) {
            sites.put(key, false);
        }

        check(!site(cache, 0, 0) && sites.size() == 8192, "False site hits retain a full cache");
        site(cache, 64, 64);
        check(sites.size() == 1, "A site miss clears a full cache");
        sites.clear();
        sites.put(0L, true);
        for (int[] point : new int[][] { { 0, 64 }, { 0, -64 }, { 64, 0 }, { -64, 0 } }) {
            sites.put(key(point[0], point[1]), false);
        }

        for (long key = 100000; owners.size() < 8192; key++) {
            owners.put(key, "old_owner");
        }

        resolve(placement, cache, 0);
        check(owners.size() == 1 && owners.containsKey(0L), "Owner capacity clears before storing the discovered component");
        var original = new BiomeChoice("plains", "L", "input");
        check(placement.islandVariant(second, 0, 0, original) == original && field(cache, "sampler") == first,
            "Ineligible inputs preserve identity and do not reset caches");
        long sentinel = key(1000000, 1000000);
        owners.put(sentinel, "old_owner");
        sites.put(sentinel, true);
        island(placement, second, 0, 0);
        check(field(cache, "sampler") == second && !owners.containsKey(sentinel) && !sites.containsKey(sentinel),
            "Sampler reset clears both island caches");
        Object[] workerCache = new Object[1];
        var worker = new Thread(new Runnable() {

            public void run() {

                try {
                    workerCache[0] = cache(placement, first);
                }
                catch (Exception exception) {
                    workerCache[0] = exception;
                }
            }
        });
        worker.start();
        worker.join();
        check(workerCache[0] != null && workerCache[0] != cache && !(workerCache[0] instanceof Exception),
            "Island caches are isolated between threads");
    }

    private static PlacementDefinitions definitions(boolean competition) {

        var documents = PlacementDefinitions.baseline().documents();
        if (competition) {
            for (String name : new String[] { "beach_hosts", "island_hosts" }) {
                var group = documents.get(new DefinitionKey("rtg:placement", "rtg:" + name))
                    .getAsJsonArray("groups").get(0).getAsJsonObject();
                group.add("alternatives", JsonParser.parseString("""
                    [{"biome":"minecraft:plains","family":"L","weight":1,"when":[]}]
                    """));
            }
        }

        return PlacementDefinitions.compile(new View(documents));
    }

    private static Object cache(MaritimeVariants placement, Climate.Sampler sampler) throws Exception {

        Object cache = ((ThreadLocal<?>) field(field(placement, "islands"), "local")).get();
        var field = cache.getClass().getDeclaredField("sampler");
        field.setAccessible(true);
        field.set(cache, sampler);
        return cache;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static String resolve(MaritimeVariants placement, Object cache, long start) throws Exception {

        var method = IslandPlacement.class.getDeclaredMethod("resolveOwner", cache.getClass(), long.class);
        method.setAccessible(true);
        return (String) method.invoke(field(placement, "islands"), cache, start);
    }

    private static String island(MaritimeVariants placement, Climate.Sampler sampler, int x, int z) throws Exception {

        var method = IslandPlacement.class.getDeclaredMethod("biome", Climate.Sampler.class, int.class, int.class);
        method.setAccessible(true);
        return (String) method.invoke(field(placement, "islands"), sampler, x, z);
    }

    private static boolean site(Object cache, int x, int z) throws Exception {

        var method = IslandPlacement.class.getDeclaredMethod("site", cache.getClass(), int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, cache, x, z);
    }

    private record View(Map<DefinitionKey, JsonObject> documents) implements DefinitionView {

        public Set<DefinitionKey> keys() {

            return documents.keySet();
        }

        public JsonObject document(DefinitionKey key) {

            return documents.get(key).deepCopy();
        }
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
