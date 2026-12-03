package com.whichonespink.rtg.forge.test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraftforge.common.util.ClearableLazy;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;
import com.whichonespink.rtg.forge.ForgeFeatureOrder;

/**
 * Verifies lazy cache invalidation and attachment preservation on Forge.
 */
final class ForgeFeatureOrderChecks {

    static void run(MinecraftServer server) {

        var biome = server.registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS);
        var features = server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).listElements().limit(
            2).toList();
        var fixture = new MutableFeatures(biome, features.get(1));
        var state = new ForgeFeatureOrder(new FixedBiomeSource(biome), fixture, ClearableLazy.concurrentOf(fixture));
        state.order().get();
        state.order().get();
        ForgeStartupTest.require(fixture.builds.get() == 1, "memoized before invalidation");
        state.attach(List.of(new Attachment("fixture", biome, 0, features.getFirst(), "fixture-policy")));
        ForgeStartupTest.require(state.settings(biome).hasFeature(features.getFirst().value()),
            "attached feature visible");
        ForgeStartupTest.require("fixture-policy".equals(state.identity(features.getFirst().value())),
            "attachment identity");
        fixture.changed = true;
        state.refresh();
        ForgeStartupTest.require(fixture.builds.get() == 1, "refresh stays lazy");
        var order = state.order().get();
        ForgeStartupTest.require(fixture.builds.get() == 2, "original cache rebuilt");
        ForgeStartupTest.require(state.settings(biome).hasFeature(features.get(1).value()),
            "modified native settings visible");
        ForgeStartupTest.require(state.settings(biome).hasFeature(features.getFirst().value()),
            "attachment survives refresh");
        ForgeStartupTest.require(order.getFirst().features().getFirst() == features.get(1).value(),
            "native index precedes attachment");
        boolean rejected = false;
        try {
            state.attach(List.of(new Attachment("again", biome, 0, features.getFirst(), "fixture-policy")));
        }
        catch (IllegalStateException expected) {
            rejected = true;
        }

        ForgeStartupTest.require(rejected, "second nonempty attachment rejected");
    }

    private static final class MutableFeatures implements Function<Holder<Biome>, BiomeGenerationSettings>,
        Supplier<List<FeatureSorter.StepFeatureData>> {

        private final Holder<Biome> biome;
        private final Holder<PlacedFeature> feature;
        private final AtomicInteger builds = new AtomicInteger();
        private boolean changed;

        private MutableFeatures(Holder<Biome> biome, Holder<PlacedFeature> feature) {

            this.biome = biome;
            this.feature = feature;
        }

        @Override
        public BiomeGenerationSettings apply(Holder<Biome> biome) {

            var builder = new BiomeGenerationSettings.PlainBuilder();
            if (changed) {
                builder.addFeature(0, feature);
            }

            return builder.build();
        }

        private List<HolderSet<PlacedFeature>> features(Holder<Biome> biome) {

            return apply(biome).features();
        }

        @Override
        public List<FeatureSorter.StepFeatureData> get() {

            builds.incrementAndGet();
            return FeatureSorter.buildFeaturesPerStep(List.of(biome), this::features, true);
        }
    }

}
