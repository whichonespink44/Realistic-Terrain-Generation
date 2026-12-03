package com.whichonespink.rtg.biome;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Checks biome-source binding, resolved lookup order and registry holder identity.
 *
 * <p>The GameTest starts with unbound noise settings, then binds placement definitions and checks
 * aliases, fallback biomes and immutable collections. Ordered fingerprints protect iteration that
 * can affect decoration behaviour. It also runs mode-detection and profile-selection checks.</p>
 *
 * <p>Vanilla fingerprints retain the original baseline. BOP fingerprints were captured before the
 * multiloader restructure with the dependency versions pinned in gradle/bop-audit.gradle.</p>
 */
public final class ResolvedBiomesTest {

    @GameTest
    public void bindingAndOrder(GameTestHelper test) throws Exception {

        var registries = test.getLevel().registryAccess();
        var registry = registries.lookupOrThrow(Registries.BIOME);
        var plains = registry.getOrThrow(Biomes.PLAINS);
        var extra = registry.getOrThrow(Biomes.BASALT_DELTAS);
        var fallback = new FixedBiomeSource(extra);
        var settings = Holder.Reference.createStandAlone(new HolderOwner<NoiseGeneratorSettings>() {
        }, ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse("rtg:terrain")));
        var source = new RtgBiomeSource(fallback, settings);
        test.assertTrue(source.possibleBiomes().equals(fallback.possibleBiomes()),
            "Early possible biomes use the fallback without reading unbound settings");
        source.bindPlacement(PlacementDefinitions.baseline(), registry);
        var ordered = source.possibleBiomes();
        test.assertTrue(ordered.contains(plains) && ordered.contains(extra),
            "Binding replaces the early fallback collection and retains extra fallback biomes");
        test.assertTrue(source.possibleBiomes() == ordered, "Resolved biome collection is reused");
        var lookup = lookup(source);
        test.assertTrue(lookup.get("plains") == plains && lookup.get("minecraft:plains") == plains,
            "Short vanilla aliases retain holder identity");
        test.assertTrue(lookup.get("minecraft:basalt_deltas") == extra && lookup.get("basalt_deltas") == extra,
            "Fallback-only biomes retain aliases");
        try {
            lookup.clear();
            throw new AssertionError("Lookup must be immutable");
        }
        catch (UnsupportedOperationException expected) {
        }

        try {
            ordered.clear();
            throw new AssertionError("Possible biomes must be immutable");
        }
        catch (UnsupportedOperationException expected) {
        }

        var orderDigest = MessageDigest.getInstance("SHA-256");
        for (var biome : ordered) {
            update(orderDigest, biome.unwrapKey().orElseThrow().identifier().toString());
        }

        var featureDigest = MessageDigest.getInstance("SHA-256");
        var placed = registries.lookupOrThrow(Registries.PLACED_FEATURE);
        var steps = FeatureSorter.buildFeaturesPerStep(new ArrayList<>(ordered), ResolvedBiomesTest::features, true);
        for (int step = 0; step < steps.size(); step++) {
            update(featureDigest, Integer.toString(step));
            var data = steps.get(step);
            for (var feature : data.features()) {
                update(featureDigest, placed.getResourceKey(feature).orElseThrow().identifier().toString());
                update(featureDigest, Integer.toString(data.indexMapping().applyAsInt(feature)));
            }
        }

        boolean bop = FabricLoader.getInstance().isModLoaded("biomesoplenty");
        String biomeOrder = HexFormat.of().formatHex(orderDigest.digest());
        String featureOrder = HexFormat.of().formatHex(featureDigest.digest());

        String expectedBiomeOrder;
        if (bop) {
            expectedBiomeOrder = "6d51172537253f575975455bb0d8059500cfb43d087fbd388694f15e3d5d57f6";
        }
        else {
            expectedBiomeOrder = "b386704f728b34218e0fa7b314d4b1b63096773482cd74a4d802934c7951b972";
        }

        test.assertTrue(biomeOrder.equals(expectedBiomeOrder),
            "Exact biome iteration order matches the baseline for the installed mod set (BOP="
                + bop + "): " + biomeOrder);
        String expectedFeatureOrder;
        if (bop) {
            expectedFeatureOrder = "52630b29f1d57168ee4cf249a7e74821a2b7c0dd19eec6255b5dfaeecd6f67d0";
        }
        else {
            expectedFeatureOrder = "674ce2f7ec68940a0e460d18861e4e04d5938cda257382fdedbff632b97ba20e";
        }

        test.assertTrue(featureOrder.equals(expectedFeatureOrder),
            "Native feature order and scheduling indices match the baseline for the installed mod set (BOP="
                + bop + "): " + featureOrder);
        source.bindBiomes(registry);
        test.assertTrue(new ArrayList<>(source.possibleBiomes()).equals(new ArrayList<>(ordered)),
            "Registry rebinding preserves exact biome iteration order");
        test.assertTrue(source.possibleBiomes() != ordered, "Registry rebinding rebuilds the resolved collection");
        try {
            source.bindPlacement(PlacementDefinitions.baseline(), registry);
            throw new AssertionError("Bound placement rules must reject replacement");
        }
        catch (IllegalStateException expected) {
            test.assertTrue(expected.getMessage().contains("already bound"), "Placement binding remains single-use");
        }

        var otherRegistry = new Lookup(registry, false);
        var other = new RtgBiomeSource(fallback, settings);
        other.bindPlacement(PlacementDefinitions.baseline(), otherRegistry);
        test.assertTrue(lookup(other).get("plains") == otherRegistry.plains,
            "Each world resolves against its own biome holders");
        test.assertTrue(lookup(source).get("plains") == plains, "Binding another world cannot change the first");
        other.bindBiomes(registry);
        test.assertTrue(lookup(other).get("plains") == plains, "Rebinding replaces old holder aliases");
        var missing = new RtgBiomeSource(new FixedBiomeSource(plains), settings);
        try {
            missing.bindPlacement(PlacementDefinitions.baseline(), new Lookup(registry, true));
            throw new AssertionError("Missing required biome must fail binding");
        }
        catch (IllegalArgumentException expected) {
            test.assertTrue(expected.getMessage().equals("RTG placement biome minecraft:plains is absent from this "
                    + "world's registry; declared by " + PlacementDefinitions.baseline().origin("biome_relationships")),
                "Missing biome error retains its contributing definition");
        }

        var vanillaSettings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
            .getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var inactive = new RtgBiomeSource(fallback, vanillaSettings);
        test.assertTrue(inactive.getNoiseBiome(0, 0, 0, null) == extra,
            "Inactive RTG source delegates to the original biome source");
        BiomeSelectionModeTest.run(test);
        ProfileBiomeSelectionTest.run(test);
        test.succeed();
    }

    private static List<HolderSet<PlacedFeature>> features(Holder<Biome> biome) {

        return biome.value().getGenerationSettings().features();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Holder<Biome>> lookup(RtgBiomeSource source) throws Exception {

        var resolve = RtgBiomeSource.class.getDeclaredMethod("completeBiomes");
        resolve.setAccessible(true);
        Object result = resolve.invoke(source);
        var map = result.getClass().getDeclaredMethod("biomes");
        map.setAccessible(true);
        return (Map<String, Holder<Biome>>) map.invoke(result);
    }

    private static final class Lookup implements HolderGetter<Biome> {

        private final HolderGetter<Biome> delegate;
        private final boolean missing;
        private final Holder.Reference<Biome> plains = Holder.Reference.createStandAlone(new HolderOwner<Biome>() {
        }, Biomes.PLAINS);

        Lookup(HolderGetter<Biome> delegate, boolean missing) {

            this.delegate = delegate;
            this.missing = missing;
        }

        @Override
        public Optional<Holder.Reference<Biome>> get(ResourceKey<Biome> key) {

            if (key.equals(Biomes.PLAINS)) {
                if (missing) {
                    return Optional.empty();
                }

                return Optional.of(plains);
            }

            return delegate.get(key);
        }

        @Override
        public Optional<HolderSet.Named<Biome>> get(TagKey<Biome> tag) {

            return delegate.get(tag);
        }
    }

    private static void update(MessageDigest digest, String value) {

        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }
}
