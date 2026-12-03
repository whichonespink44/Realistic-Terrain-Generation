package com.whichonespink.rtg.biome.placement;

import java.util.List;
import java.util.Map;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Checks cached terrain decisions used by the biome-placement pipeline.
 *
 * <p>Controlled samplers and seeded cache entries verify positive and negative answers, capacity
 * boundaries and sampler replacement. Nested bank fixtures check that dependent queries retain
 * their own cache behaviour. BiomePlacementRegressionTest invokes this helper suite.</p>
 */
final class BiomePlacementQueriesTest {

    private static final String[] DECISIONS = {"shores", "openBanks", "wetlandPockets", "inlandChannels"};
    private static final BiomePlacementQueries.Point MARGIN = point(62, false, true);

    static void run() throws Exception {

        for (String name : DECISIONS) {
            for (boolean value : new boolean[]{false, true}) {
                var fixture = new Fixture();
                var answers = map(fixture.queries, name);
                Object saved = answer(name, value);
                answers.put(0L, saved);
                fixture.samples[0] = 0;
                Object actual = query(fixture.queries, fixture.sampler, name);
                check(actual.equals(saved), "Warm " + name + " retains " + value);
                check(fixture.samples[0] == 0, "Warm decisions do not resample terrain");
                if (name.equals("shores")) {
                    check(actual == saved, "Warm shore results retain identity");
                }
            }

            for (int size : new int[]{8191, 8192}) {
                var fixture = new Fixture();
                var answers = map(fixture.queries, name);
                fill(answers, size, answer(name, true));
                check(query(fixture.queries, fixture.sampler, name).equals(answer(name, false)),
                    "Dry fixture computes a negative " + name + " decision");
                int expectedSize = size == 8192 ? 1 : 8192;
                check(answers.size() == expectedSize && answers.containsKey(0L),
                    "Decision capacity preserves clear-all insertion boundary for " + name);
                int samples = fixture.samples[0];
                query(fixture.queries, fixture.sampler, name);
                check(answers.size() == expectedSize && samples == fixture.samples[0],
                    "Cached negative decisions are retained at capacity");
            }
        }

        nestedBank(false);
        nestedBank(true);
    }

    static void directSamplerChanges() throws Exception {

        for (String name : DECISIONS) {
            var fixture = new Fixture();
            for (String other : DECISIONS) {
                map(fixture.queries, other).put(0L, answer(other, true));
                map(fixture.queries, other).put(Long.MAX_VALUE, answer(other, true));
            }

            var next = new Fixture();
            check(query(fixture.queries, next.sampler, name).equals(answer(name, false)),
                "Direct " + name + " entry must discard the previous sampler's answer");
            for (String other : DECISIONS) {
                check(!map(fixture.queries, other).containsKey(Long.MAX_VALUE),
                    "Direct entry resets every decision cache");
            }

            check(field(cache(fixture.queries), "sampler") == next.sampler, "Direct entry binds the new sampler");
            check(map(fixture.queries, "points").get(0L) != fixture.centre,
                "Direct entry discards old point objects too");
        }
    }

    private static void nestedBank(boolean open) throws Exception {

        var fixture = new Fixture();
        var points = map(fixture.queries, "points");
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                int step = dx != 0 && dz != 0 ? 12 : 16;
                for (int distance : new int[]{1, 2, -3, 3}) {
                    points.put(key(dx * step * distance, dz * step * distance), point(70, false, false));
                }
            }
        }

        points.put(key(-12, -12), point(70, true, false));
        points.put(key(36, 36), point(130, false, false));
        var answers = map(fixture.queries, "openBanks");
        int[] callbacks = {0};
        var selection = new BiomePlacementQueries.BankSelection() {
            public BiomeChoice choose(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

                callbacks[0]++;
                check(sampler == fixture.sampler && x == -36 && y == 320 && z == -36 && arid,
                    "Bank callback retains its sampler, coordinates and mode");
                var site = fixture.queries.point(sampler, x, z);
                fixture.queries.shore(sampler, x, z, site.height());
                fill(answers, 8192, Boolean.FALSE);
                return new BiomeChoice(open ? "plains" : "forest", "L", "fixture");
            }
        };
        check(fixture.queries.openBank(fixture.sampler, 0, 0, 70, true, selection) == open,
            "Nested bank selection result");
        check(callbacks[0] == 1 && answers.size() == 1 && answers.get(0L).equals(open),
            "Capacity is checked after nested work, before storing the bank result");
        check(fixture.queries.openBank(fixture.sampler, 0, 0, 70, true, selection) == open && callbacks[0] == 1,
            "Both positive and negative bank results avoid repeated callbacks");
    }

    private static Object query(BiomePlacementQueries queries, Climate.Sampler sampler, String name) {

        return switch (name) {
            case "shores" -> queries.shore(sampler, 0, 0, 128);
            case "openBanks" -> queries.openBank(sampler, 0, 0, 128, false, BiomePlacementQueriesTest::unexpectedBank);
            case "wetlandPockets" -> queries.enclosedWetland(sampler, 0, 0, MARGIN);
            case "inlandChannels" -> queries.inlandChannel(sampler, 0, 0);
            default -> throw new AssertionError(name);
        };
    }

    private static BiomeChoice unexpectedBank(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        throw new AssertionError("Dry terrain must not invoke bank selection");
    }

    private static Object answer(String name, boolean value) {

        if (name.equals("shores")) {
            return new BiomePlacementQueries.Shore(value, value);
        }

        return value;
    }

    private static void fill(Map<Long, Object> map, int count, Object value) {

        for (int i = 1; i <= count; i++) {
            map.put((long) i, value);
        }
    }

    private static BiomePlacementQueries.Point point(double height, boolean channel, boolean margin) {

        return new BiomePlacementQueries.Point(height, false, false, channel, false, margin,
            new TerrainSignals(.5, 0, 0, 0, .5));
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static Object field(Object owner, String name) throws Exception {

        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static Object cache(BiomePlacementQueries queries) throws Exception {

        return ((ThreadLocal<?>) field(queries, "local")).get();
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Object> map(BiomePlacementQueries queries, String name) throws Exception {

        return (Map<Long, Object>) field(cache(queries), name);
    }

    private static final class Fixture {

        private final int[] samples = {0};
        private final Climate.Sampler sampler = new Climate.Sampler(new Probe(0, samples), new Probe(0, samples),
            new Probe(.5, samples), new Probe(0, samples), new Probe(0, samples), new Probe(.5, samples), List.of());
        private final BiomePlacementQueries queries = new BiomePlacementQueries(new InitialBiomeSelection());
        private final BiomePlacementQueries.Point centre = queries.point(sampler, 0, 0);
    }

    private record Probe(double value, int[] samples) implements DensityFunction.SimpleFunction {

        public double compute(FunctionContext context) {

            samples[0]++;
            return value;
        }

        public double minValue() {

            return value;
        }

        public double maxValue() {

            return value;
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
