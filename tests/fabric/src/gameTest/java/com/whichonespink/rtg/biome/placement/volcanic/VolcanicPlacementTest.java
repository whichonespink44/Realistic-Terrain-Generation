package com.whichonespink.rtg.biome.placement.volcanic;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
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
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.upland.UplandPlacement;
import com.whichonespink.rtg.biome.placement.upland.UplandTerrainQueries;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Checks volcanic host eligibility, anchor searches and regional choices.
 *
 * <p>Disabled, competing and owned-region fixtures exercise family gates and height boundaries.
 * Recorded results and targeted cache fixtures protect anchor reuse, province draws and search
 * behaviour. Lazy-qualification checks guard against sampling rejected candidates unnecessarily.</p>
 */
public final class VolcanicPlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (String mode : new String[]{"disabled", "competition", "owned"}) {
            var definitions = definitions(mode);
            var placement = new VolcanicPlacement(definitions);
            var uplands = new UplandPlacement(definitions, null);
            for (String family : new String[]{"M", "P", "L", "U", "D", "H", "O", "R", "C", "I", "W"}) {
                boolean eligible = placement.eligible(new BiomeChoice("plains", family, "input"));
                check(eligible == (mode.equals("competition")
                        && Set.of("M", "P", "L", "U", "D", "H").contains(family)),
                    "Volcanic competition and host-family eligibility");
            }

            for (var sampler : new Climate.Sampler[]{first, second, first}) {
                for (int x : new int[]{-129, -128, -1, 0, 127, 128, 4096}) {
                    for (int z : new int[]{-65, 0, 192}) {
                        long[] anchors = nearby(placement, sampler, uplands, x, z);
                        update(digest, Arrays.toString(anchors));
                        check(nearby(placement, sampler, uplands, x, z) == anchors, "Warm tiles reuse anchor arrays");
                        var signals = TerrainSignals.sample(sampler, x, z);
                        var original = new BiomeChoice("plains", "L", "input");
                        for (double height : new double[]{63, 64, 94, 133, 134, 220}) {
                            var result = placement.apply(sampler, uplands, x, z, signals, height, original);
                            update(digest, result.toString());
                            update(digest, Boolean.toString(result == original));
                        }
                    }
                }
            }
        }

        var placement = new VolcanicPlacement(definitions("competition"));
        Object cache = cache(placement, first);
        var tiles = map(cache, "tiles");
        var original = new BiomeChoice("forest", "U", "input");
        for (int distance : new int[]{0, 1, 239, 240, 254, 255, 383, 384, 385}) {
            tiles.put(key(Math.floorDiv(distance, 128), 0), new long[]{0L});
            for (double humidity : new double[]{-1, 0, 1}) {
                var climate = new TerrainSignals(.5, -.5, .5, humidity, .5);
                double face = 94 + distance * .21;
                for (double height : new double[]{Math.nextDown(64.), 64, Math.nextDown(face), face,
                    Math.nextUp(face), Math.nextDown(134.), 134, 250}) {
                    var result = placement.apply(first, null, distance, 0, climate, height, original);
                    if (distance == 385) {
                        check(result == original, "Outside the influence radius keeps the original object");
                    }

                    update(digest, result.toString());
                    update(digest, Boolean.toString(result == original));
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "b9bd527b0935ef597843c2b0adcbb469dca12c1faafd179bcda35ee533cd1faa"),
            "Exact volcanic anchor arrays, placement boundaries, choices and retained identity");
        provinceDraws(first, second);
        searchAndCaches(first, second);
        lazyQualification(first);
    }

    private static void provinceDraws(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (DensityFunction weirdness : new DensityFunction[]{first.weirdness(), second.weirdness(),
            DensityFunctions.constant(0)}) {
            var sampler = new Climate.Sampler(first.temperature(), first.humidity(), first.continentalness(),
                first.erosion(), DensityFunctions.constant(1), weirdness, List.of());
            var placement = new VolcanicPlacement(definitions("competition"));
            var uplands = new UplandPlacement();
            var bind = UplandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            bind.setAccessible(true);
            Object owner = bind.invoke(uplands, sampler);
            var nodes = map(field(owner, "terrain"), "nodes");
            var core = new UplandTerrainQueries.Context(200, 1, 0, .5, 0, 0, 0, 1, 1, 60, 0);
            Object cache = cache(placement, sampler);
            int accepted = 0;
            int rejected = 0;
            for (int x = -32769; x <= 32769; x += 1021) {
                nodes.put(key(x, -x), core);
                boolean selected = anchor(placement, cache, uplands, x, -x);
                if (selected) {
                    accepted++;
                }
                else {
                    rejected++;
                }

                update(digest, Boolean.toString(selected));
            }

            check(accepted > 0 && rejected > 0, "Province fixtures exercise both outcomes with qualifying terrain");
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "2a8f732bb6d8c8e97f3db0d69afd5deba4ee84ba9c36c7a9b603f395b2d22802"),
            "Exact province draws across positive and negative regions, including the zero-seed fallback");
    }

    private static void searchAndCaches(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var placement = new VolcanicPlacement(definitions("disabled"));
        Object cache = cache(placement, first);
        var anchors = map(cache, "anchors");
        var tiles = map(cache, "tiles");
        var expected = new ArrayList<Long>();
        for (int x = -512; x <= 384; x += 128) {
            for (int z = -512; z <= 384; z += 128) {
                long position = key(x, z);
                anchors.put(position, true);
                expected.add(position);
            }
        }

        long[] found = nearby(placement, first, null, -1, -1);
        check(found.length == 64, "Negative tile searches include all 64 grid sites");
        for (int i = 0; i < found.length; i++) {
            check(found[i] == expected.get(i), "Anchor search order");
        }

        anchors.clear();
        for (long position = 0; anchors.size() < 8192; position++) {
            anchors.put(position, false);
        }

        check(!anchor(placement, cache, null, 0, 0) && anchors.size() == 8192,
            "False anchor hits retain a full cache");
        check(!anchor(placement, cache, null, 1, 0) && anchors.size() == 1,
            "Anchor misses clear a full cache");
        for (long position = 0; tiles.size() < 2048; position++) {
            tiles.put(position, found);
        }

        check(nearby(placement, first, null, -1, -1) == found && tiles.size() == 2048,
            "Tile hits retain a full cache");
        nearby(placement, first, null, 8192, 0);
        check(tiles.size() == 1, "Tile misses clear a full cache");
        long sentinel = key(1000000, 1000000);
        anchors.put(sentinel, true);
        tiles.put(sentinel, found);
        nearby(placement, second, null, 0, 0);
        check(field(cache, "sampler") == second && !anchors.containsKey(sentinel) && !tiles.containsKey(sentinel),
            "Sampler changes clear both caches");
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
            "Volcanic caches are isolated between threads");
    }

    private static void lazyQualification(Climate.Sampler source) throws Exception {

        for (String mode : new String[]{"disabled", "owned"}) {
            for (double depth : new double[]{.18, Math.nextUp(.18)}) {
                var calls = new ArrayList<String>();
                var sampler = new Climate.Sampler(new Probe("temperature", source.temperature(), calls),
                    source.humidity(), source.continentalness(), source.erosion(),
                    new Probe("depth", DensityFunctions.constant(depth), calls), source.weirdness(), List.of());
                var placement = new VolcanicPlacement(definitions(mode));
                var uplands = new UplandPlacement();
                Object cache = cache(placement, sampler);
                anchor(placement, cache, uplands, 0, 0);
                if (mode.equals("disabled")) {
                    check(calls.isEmpty(), "Unowned provinces skip depth and upland queries");
                }
                else if (depth == .18) {
                    check(calls.equals(List.of("depth:0:0")), "Depth cutoff is strict and skips upland queries");
                }
                else {
                    check(calls.getFirst().equals("depth:0:0") && calls.contains("temperature:0:0"),
                        "Owned sites above the cutoff query depth before upland qualification");
                }

                calls.clear();
                anchor(placement, cache, uplands, 0, 0);
                check(calls.isEmpty(), "Cached qualification skips terrain sampling");
            }
        }
    }

    private static PlacementDefinitions definitions(String mode) {

        var documents = PlacementDefinitions.baseline().documents();

        // A registered non-stony biome exercises province ownership without requiring BOP.
        var group = documents.get(new DefinitionKey("rtg:placement", "rtg:volcanic_provinces"))
            .getAsJsonArray("groups").get(0).getAsJsonObject();
        if (mode.equals("competition")) {
            group.add("alternatives", JsonParser.parseString("""
                [{"biome":"minecraft:jagged_peaks","family":"M","weight":1,"when":[]}]
                """));
        }
        else if (mode.equals("owned")) {
            group.add("candidates", JsonParser.parseString("""
                [{"biome":"minecraft:jagged_peaks","family":"M","priority":0,"when":[]}]
                """));
        }

        return PlacementDefinitions.compile(new View(documents));
    }

    private static Object cache(VolcanicPlacement placement, Climate.Sampler sampler) throws Exception {

        Object cache = ((ThreadLocal<?>) field(placement, "local")).get();
        var field = cache.getClass().getDeclaredField("sampler");
        field.setAccessible(true);
        field.set(cache, sampler);
        return cache;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static long[] nearby(VolcanicPlacement placement, Climate.Sampler sampler, UplandPlacement uplands,
                                 int x, int z) throws Exception {

        var method = VolcanicPlacement.class.getDeclaredMethod("nearby", Climate.Sampler.class,
            UplandPlacement.class, int.class, int.class);
        method.setAccessible(true);
        return (long[]) method.invoke(placement, sampler, uplands, x, z);
    }

    private static boolean anchor(VolcanicPlacement placement, Object cache, UplandPlacement uplands,
                                  int x, int z) throws Exception {

        var method = VolcanicPlacement.class.getDeclaredMethod("anchor", cache.getClass(),
            UplandPlacement.class, int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(placement, cache, uplands, x, z);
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
