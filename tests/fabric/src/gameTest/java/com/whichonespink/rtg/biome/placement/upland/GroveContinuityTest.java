package com.whichonespink.rtg.biome.placement.upland;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;

/**
 * Checks connected support and fallback choices for grove continuity.
 *
 * <p>Controlled neighbourhoods cover supported groves, small patches, ties and fallback cases.
 * The digest includes visited interior samples as well as final choices, protecting the bounded
 * search and its positive and negative cache entries.</p>
 */
public final class GroveContinuityTest {

    public static void run(Climate.Sampler sampler) throws Exception {

        var digest = MessageDigest.getInstance("SHA-256");
        for (String mode : new String[]{"supported", "small", "tie", "fallback"}) {
            for (int position : new int[]{0, -1, -64, 63}) {
                var fixture = new Fixture(sampler, mode, position);
                var result = fixture.choose(position);
                String expected = switch (mode) {
                    case "supported" -> "cherry_grove";
                    case "small", "tie" -> "forest";
                    default -> "meadow";
                };
                check(result.biome().equals(expected), "Grove outcome: " + mode);
                digest.update((mode + position + result + fixture.interiors.toString())
                    .getBytes(StandardCharsets.UTF_8));
                check(result.equals(fixture.choose(position)), "Warm grove result: " + mode);
                if (mode.equals("supported")) {
                    check(fixture.interiors.size() == 12, "Bounded connected support caches twelve samples");
                    for (boolean supported : fixture.interiors.values()) {
                        check(supported, "Supported samples share the positive result");
                    }
                }
                else if (mode.equals("small")) {
                    check(fixture.interiors.size() == 1 && fixture.interiors.containsValue(false),
                        "Small grove caches negative support only for visited grove samples");
                }
                else {
                    check(fixture.interiors.isEmpty(), "Non-grove starts are not cached as interiors");
                }
            }
        }

        check(HexFormat.of().formatHex(digest.digest()).equals(
                "04c0326268d8569561a4b9b8e0953608546d1c27b89df990a0c00b9de23039d2"),
            "Exact grove choices and visited-sample cache contents");
    }

    private static final class Fixture {

        private final UplandPlacement placement = new UplandPlacement();
        private final Climate.Sampler sampler;
        private final Map<Long, Boolean> interiors;
        private final BiomeChoice cherry = new BiomeChoice("cherry_grove", "U", "input");

        @SuppressWarnings("unchecked")
        private Fixture(Climate.Sampler sampler, String mode, int position) throws Exception {

            this.sampler = sampler;
            var method = UplandPlacement.class.getDeclaredMethod("cache", Climate.Sampler.class);
            method.setAccessible(true);
            Object cache = method.invoke(placement, sampler);
            var regionField = cache.getClass().getDeclaredField("regions");
            regionField.setAccessible(true);
            var regions = (Map<Long, BiomeChoice>) regionField.get(cache);
            var interiorField = cache.getClass().getDeclaredField("interiors");
            interiorField.setAccessible(true);
            interiors = (Map<Long, Boolean>) interiorField.get(cache);
            int grid = Math.floorDiv(position, 64) * 64;
            for (int dx = -16; dx <= 16; dx++) {
                for (int dz = -16; dz <= 16; dz++) {
                    String biome = "ocean";
                    if (mode.equals("supported") || mode.equals("small") && dx == 0 && dz == 0) {
                        biome = "cherry_grove";
                    }
                    else if (mode.equals("small")) {
                        biome = "forest";
                    }
                    else if (mode.equals("tie") && dx == -1) {
                        if (dz == -1) {
                            biome = "forest";
                        }
                        else if (dz == 0) {
                            biome = "birch_forest";
                        }
                    }

                    int x = grid + dx * 64;
                    int z = grid + dz * 64;
                    regions.put(key(x, z), new BiomeChoice(biome, "U", x + ":" + z));
                }
            }
        }

        private BiomeChoice unexpected(Integer x, Integer z) {

            throw new AssertionError("Unexpected regional cache miss: " + x + ":" + z);
        }

        private BiomeChoice choose(int position) throws Exception {

            var field = UplandPlacement.class.getDeclaredField("groveContinuity");
            field.setAccessible(true);
            var continuity = (GroveContinuity) field.get(placement);
            return continuity.apply(interiors, sampler, position, position, cherry, this::unexpected, this::unexpected);
        }
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
