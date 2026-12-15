package com.whichonespink.rtg.biome;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Checks profile-based biome selection across climate and height boundaries.
 *
 * <p>Recording lookups and fallback sources verify lazy resolution, holder identity and call order.
 * A fixed digest protects choices across the fixture combinations, including neighbouring
 * floating-point values. ResolvedBiomesTest supplies the registry-backed test context.</p>
 */
final class ProfileBiomeSelectionTest {

    static void run(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var base = test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
            .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var settings = BiomeSelectionModeTest.marked(base, "rtg:terrain/experiment/profile_signal");
        var calls = new ArrayList<String>();
        var lookup = new Lookup(registry, calls);
        var fallback = new Fallback(registry.getOrThrow(Biomes.OCEAN), calls);
        var source = new RtgBiomeSource(fallback, Holder.direct(settings), lookup);
        check(calls.isEmpty(), "Constructing a profile source does not resolve its palette");
        var digest = MessageDigest.getInstance("SHA-256");
        var outputs = new HashSet<String>();
        for (var biome : List.of(Biomes.OCEAN, Biomes.FOREST, Biomes.JAGGED_PEAKS, Biomes.STONY_PEAKS,
            Biomes.FROZEN_PEAKS, Biomes.LUSH_CAVES, Biomes.DRIPSTONE_CAVES, Biomes.DEEP_DARK)) {
            fallback.biome = registry.getOrThrow(biome);
            for (double continentality : new double[] { Math.nextDown(.05), .05, Math.nextUp(.05) }) {
                for (double erosion : new double[] { -.45, -.25, .05, .3, .4 }) {
                    for (double height : new double[] { 72, 115, 155 }) {
                        double depth = (height - 128) / 128;
                        for (double d : new double[] { Math.nextDown(depth), depth, Math.nextUp(depth) }) {
                            for (int y : new int[] { -16, 10, 20, 40 }) {
                                for (double temperature : new double[] { Math.nextDown(.05), .05, Math.nextUp(.05) }) {
                                    calls.clear();
                                    var sampler = sampler(calls, continentality, erosion, d, temperature);
                                    var result = source.getNoiseBiome(-3, y, 7, sampler);
                                    String id = result.unwrapKey().orElseThrow().identifier().toString();
                                    check(result == registry.getOrThrow(result.unwrapKey().orElseThrow()),
                                        "Selection returns the original registry holder");
                                    check(calls.get(0).equals("fallback:-3:" + y + ":7"), "Fallback is queried first");
                                    outputs.add(id);
                                    update(digest, id + ":" + (result == fallback.biome) + ":" + calls);
                                }
                            }
                        }
                    }
                }
            }
        }

        check(outputs.containsAll(List.of("minecraft:plains", "minecraft:forest", "minecraft:jagged_peaks",
            "minecraft:stony_peaks", "minecraft:ocean", "minecraft:lush_caves", "minecraft:dripstone_caves",
            "minecraft:deep_dark")), "Fixtures exercise every selection branch");
        check(lookup.reads == 4, "The four profile holders are resolved only once");
        check(HexFormat.of().formatHex(digest.digest()).equals(
                "f5657ca0c49a2a89ee8ec6c004ca1674f54e2666f76f716c5991301a30710d4e"),
            "Exact profile selections, holder identity, palette resolution and sampling order");
        calls.clear();
        check(source.naturalSurfaceBiome(-1, 31, null).equals("minecraft:deep_dark"),
            "Profile surface queries retain fallback selection");
        check(calls.equals(List.of("fallback:-1:32:7")), "Surface queries use floored quart coordinates and no noise");
        source.applyWorldSettings(new WorldLayoutSettings(true, "plains"));
        calls.clear();
        check(source.getNoiseBiome(3, 2, 1, null) == registry.getOrThrow(Biomes.PLAINS) && calls.isEmpty(),
            "Forced biomes bypass profile sampling and fallback selection");

        lookup = new Lookup(registry, calls);
        lookup.missingForest = true;
        source = new RtgBiomeSource(fallback, Holder.direct(settings), lookup);
        calls.clear();
        try {
            source.getNoiseBiome(-3, 0, 7, null);
            throw new AssertionError("Missing palette entry must fail before noise sampling");
        }
        catch (IllegalStateException expected) {
            check(calls.equals(List.of("fallback:-3:0:7", "lookup:minecraft:plains", "lookup:minecraft:forest")),
                "Palette failures preserve resolution order and short-circuit sampling");
        }

        lookup.missingForest = false;
        calls.clear();
        source.getNoiseBiome(-3, 0, 7, sampler(calls, .1, .4, 0, .1));
        check(lookup.reads == 6, "Failed lazy palette resolution retries all four holders");
        check(calls.subList(0, 5).equals(List.of("fallback:-3:0:7", "lookup:minecraft:plains",
                "lookup:minecraft:forest", "lookup:minecraft:jagged_peaks", "lookup:minecraft:stony_peaks")),
            "Each source resolves its own palette before sampling");
    }

    private static Climate.Sampler sampler(List<String> calls, double c, double e, double d, double t) {

        var forbidden = new Probe("unused", 0, calls);
        return new Climate.Sampler(new Probe("temperature", t, calls), forbidden,
            new Probe("continentality", c, calls), new Probe("erosion", e, calls),
            new Probe("depth", d, calls), forbidden, List.of());
    }

    private record Probe(String name, double value, List<String> calls) implements DensityFunction.SimpleFunction {

        public double compute(FunctionContext context) {

            check(!name.equals("unused"), "Profile selection does not sample humidity or weirdness");
            check(context.blockX() == -12 && context.blockY() == 128 && context.blockZ() == 28,
                "Noise samples retain block coordinates and fixed height");
            calls.add(name);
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

    private static final class Fallback extends BiomeSource {

        private Holder<Biome> biome;
        private final List<String> calls;

        Fallback(Holder<Biome> biome, List<String> calls) {

            this.biome = biome;
            this.calls = calls;
        }

        protected MapCodec<? extends BiomeSource> codec() {

            throw new UnsupportedOperationException("Test source is not serializable");
        }

        protected Stream<Holder<Biome>> collectPossibleBiomes() {

            return Stream.of(biome);
        }

        public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {

            calls.add("fallback:" + x + ":" + y + ":" + z);
            return biome;
        }
    }

    private static final class Lookup implements HolderGetter<Biome> {

        private final HolderGetter<Biome> delegate;
        private final List<String> calls;
        private int reads;
        private boolean missingForest;

        Lookup(HolderGetter<Biome> delegate, List<String> calls) {

            this.delegate = delegate;
            this.calls = calls;
        }

        public Optional<Holder.Reference<Biome>> get(ResourceKey<Biome> key) {

            reads++;
            calls.add("lookup:" + key.identifier());
            if (missingForest && key.equals(Biomes.FOREST)) {
                return Optional.empty();
            }

            return delegate.get(key);
        }

        public Optional<HolderSet.Named<Biome>> get(TagKey<Biome> tag) {

            return delegate.get(tag);
        }
    }

    private static void update(MessageDigest digest, String value) {

        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
