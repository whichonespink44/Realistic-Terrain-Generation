package com.whichonespink.rtg.biome.placement.upland;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.PlacementTrace;

/**
 * Checks mountain-face continuation through controlled neighbourhood fixtures.
 *
 * <p>Cases cover soft terrain, disconnected support, crests, enclosed areas and ties. Recorded
 * traces and callback order protect the search as well as its result. Cache checks verify warm
 * reuse, full incoming-choice comparisons, capacity behaviour and sampler changes.</p>
 */
public final class MountainContinuationTest {

    public static void run(Climate.Sampler sampler, Climate.Sampler other) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (String mode : List.of("ordinary", "soft", "soft_rejected", "disconnected", "extended", "crest",
            "enclosed", "tie")) {
            var fixture = new Fixture(mode, sampler);
            var original = new BiomeChoice(mode.startsWith("soft") ? "forest" : "windswept_hills", "U", "input");
            var result = fixture.choose(original);
            String report = fixture.trace.finish(result).toString();
            String expected = switch (mode) {
                case "soft_rejected" -> "forest";
                case "disconnected" -> "windswept_hills";
                case "tie" -> "jagged_peaks";
                default -> "stony_peaks";
            };
            check(result.biome().equals(expected), "Continuation outcome for " + mode);
            digest.update(report.getBytes(StandardCharsets.UTF_8));
            digest.update(fixture.calls.toString().getBytes(StandardCharsets.UTF_8));
            int calls = fixture.calls.size();
            check(result == fixture.choose(original), "Face cache reuses result for " + mode);
            check(calls == fixture.calls.size(), "Face cache skips callbacks for " + mode);
            check(report.equals(fixture.trace.finish(result).toString()), "Face cache skips trace for " + mode);
            var changed = new BiomeChoice(original.biome(), original.family(), "different reason");
            fixture.choose(changed);
            check(!report.equals(fixture.trace.finish(result).toString()), "Full incoming choice guards cache");
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "80031b538a2035704b9276f17450b9a177afaa0cd261767087142692ddf6bda1"),
            "Exact continuation results, probe traces and callback order");
        var fixture = new Fixture("ordinary", sampler);
        var original = new BiomeChoice("windswept_hills", "U", "input");
        var result = fixture.choose(original);
        var faces = map(fixture.cache, "faces");
        Object saved = faces.get(key(fixture.x, fixture.z));
        for (long i = 1; faces.size() < 8192; i++) {
            faces.put(i, saved);
        }

        check(result == fixture.choose(original) && faces.size() == 8192, "Hit at face capacity retains cache");
        fixture.choose(new BiomeChoice(original.biome(), "U", "replacement"));
        check(faces.size() == 1, "Face recomputation at capacity clears cache");
        var ocean = new BiomeChoice("ocean", "O", "ineligible");
        check(fixture.placement.continueMountain(other, 0, 0, ocean, fixture::original, fixture::woodland) == ocean,
            "Ineligible host passes through");
        check(field(fixture.cache, "sampler") == sampler && faces.size() == 1,
            "Ineligible call does not reset cache for another sampler");
    }

    private static final class Fixture {

        private final String mode;
        private final Climate.Sampler sampler;
        private final int x;
        private final int z;
        private final PlacementTrace trace;
        private final UplandPlacement placement;
        private final Object cache;
        private final List<String> calls = new ArrayList<>();

        private Fixture(String mode, Climate.Sampler sampler) throws Exception {

            this.mode = mode;
            this.sampler = sampler;
            x = mode.equals("tie") ? 64 : 0;
            z = x;
            trace = new PlacementTrace(x, z);
            placement = new UplandPlacement(trace);
            var reset = UplandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            reset.setAccessible(true);
            cache = reset.invoke(placement, sampler);
            Object terrain = field(cache, "terrain");
            var shapes = map(terrain, "shapes");
            var nodes = map(terrain, "nodes");
            for (int xx = -512; xx <= 640; xx += 64) {
                for (int zz = -512; zz <= 640; zz += 64) {
                    double slope = .8;
                    double relief = 60;
                    if (mode.equals("ordinary") || mode.equals("tie")) {
                        slope = .5;
                        relief = 40;
                    }
                    else if (mode.equals("soft_rejected") || mode.equals("enclosed")) {
                        slope = .1;
                        relief = 10;
                    }

                    shapes.put(key(xx, zz), new UplandTerrainQueries.Shape(height(xx, zz), slope, relief));
                    nodes.put(key(xx, zz), new UplandTerrainQueries.Context(200, .8, .5, .2, .2,
                        .2, .2, .5, .8, 100, 60));
                }
            }
        }

        private double height(int x, int z) {

            if (mode.equals("enclosed")) {
                return 180;
            }

            if (mode.equals("extended") && (Math.abs(x) >= 256 || Math.abs(z) >= 256)) {
                return 220;
            }

            if (z == 0 && mode.equals("crest")) {
                if (x == 64) {
                    return 240;
                }

                if (x == 128) {
                    return 170;
                }
            }

            if (z == 0 && mode.equals("disconnected")) {
                if (x == 64) {
                    return 80;
                }

                if (x == 128) {
                    return 200;
                }
            }

            return 160;
        }

        private BiomeChoice choose(BiomeChoice original) {

            return placement.continueMountain(sampler, x, z, original, this::original, this::woodland);
        }

        private BiomeChoice original(Integer x, Integer z) {

            calls.add("original:" + x + ":" + z);
            return new BiomeChoice("forest", "L", "raw woodland");
        }

        private BiomeChoice woodland(Integer x, Integer z) {

            calls.add("woodland:" + x + ":" + z);
            String biome = "stony_peaks";
            if (mode.equals("extended") && Math.abs(x) < 256 && Math.abs(z) < 256) {
                biome = "plains";
            }
            else if ((mode.equals("crest") || mode.equals("disconnected"))
                && !(z == 0 && (x == 128 || mode.equals("crest") && x == 64))) {
                biome = "plains";
            }
            else if (mode.equals("tie") && x == 0 && z == 0) {
                biome = "jagged_peaks";
            }

            return new BiomeChoice(biome, "M", "regional owner");
        }
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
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

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
