package com.whichonespink.rtg.neoforge.test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.Lazy;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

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

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.PlacementIntegration;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;
import com.whichonespink.rtg.neoforge.NeoForgeFeatureOrder;
import com.whichonespink.rtg.platform.RtgContributors;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtgtest.colour.ServerBiomeColourChecks;
import com.whichonespink.rtgtest.depth.OceanDepthServerChecks;

/**
 * Runs loader contracts against a real dedicated RTG world without changing its authoring settings.
 */
@Mod("rtg_neoforge_test")
public final class NeoForgeRuntimeTest {

    public NeoForgeRuntimeTest() {

        OceanDepthServerChecks.register();
        NeoForgeServerCheckRun.register();
        NeoForgeClientSignals.register();
        NeoForge.EVENT_BUS.addListener(NeoForgeRuntimeTest::started);
    }

    private static void started(ServerStartedEvent event) {

        if (System.getProperty("rtg.test.depthStage") != null) {
            return;
        }

        try {
            run(event.getServer());
            NeoForgeClientSignals.ready(event.getServer());
            NeoForgeServerCheckRun.shutdown(event.getServer());
        }
        catch (RuntimeException | Error exception) {
            NeoForgeServerCheckRun.failed(exception);
            throw exception;
        }
    }

    private static void run(MinecraftServer server) {

        NeoForgeServerCheckRun.start("Biome colour packets");
        ServerBiomeColourChecks.run(server.registryAccess());
        System.out.println("RTG_NEOFORGE COLOUR SYNC PASS");
        NeoForgeServerCheckRun.start("Discovery and packs");
        check(RtgPlatform.isModLoaded("rtg") && !RtgPlatform.isModLoaded("fabricloader"), "loader metadata");
        check(RtgPlatform.getModInfo("rtg").isPresent(), "mod display metadata");
        check(RtgPlatform.getModInfo("rtg_missing").isEmpty(), "absent mod metadata");
        var contributors = RtgContributors.discover("rtg-placement", PlacementIntegration.class);
        check(contributors.size() == 1 && contributors.getFirst().providerId().equals("rtg"),
            "BOP contributor metadata");
        check(contributors.getFirst().getEntrypoint() ==
                RtgContributors.discover("rtg-placement", PlacementIntegration.class).getFirst().getEntrypoint(),
            "contributor instance reuse");
        check(server.getPackRepository().getAvailableIds().contains("rtg:approved_baseline"), "saved pack ID");
        var baseline = server.getPackRepository().getPack("rtg:approved_baseline");
        check(!baseline.isRequired() && !baseline.getPackSource().shouldAddAutomatically(), "baseline stays opt-in");
        NeoForgeServerCheckRun.start("Feature order and seed indexes");
        var generator = server.overworld().getChunkSource().getGenerator();
        check(generator.getBiomeSource() instanceof RtgBiomeSource, "RTG generator loaded");
        var access = (NativeFeatureAccess) generator;
        var before = access.rtg$featureOrder();
        generator.refreshFeaturesPerStep();
        var after = access.rtg$featureOrder();
        check(before.size() == after.size(), "refresh retains feature steps");
        for (int step = 0; step < before.size(); step++) {
            check(before.get(step).features().equals(after.get(step).features()), "refresh retains feature order");
            for (PlacedFeature feature : before.get(step).features()) {
                check(before.get(step).indexMapping().applyAsInt(feature)
                    == after.get(step).indexMapping().applyAsInt(feature), "refresh retains decoration seed index");
            }
        }

        NeoForgeServerCheckRun.start("Climate overrides");
        NeoForgeClimateTest.run(server);
        NeoForgeServerCheckRun.start("Feature attachments and refresh");
        checkRefresh(server);
        if (Boolean.getBoolean("rtg.test.requireBop")) {
            NeoForgeServerCheckRun.start("BOP integration");
        }

        NeoForgeBopTest.run(server);
        NeoForgeServerCheckRun.start("Chunk generation");
        server.overworld().getChunk(2, 2);
        System.out.println(
            "RTG_NEOFORGE SERVER PASS: discovery, packs, feature refresh, attachments and generated chunk");
    }

    private static void checkRefresh(MinecraftServer server) {

        var biome = server.registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS);
        var features = server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).listElements().limit(
            2).toList();
        var fixture = new MutableFeatures(biome, features.get(1));
        var state = new NeoForgeFeatureOrder(new FixedBiomeSource(biome), fixture, Lazy.of(fixture));
        state.order().get();
        state.order().get();
        check(fixture.builds.get() == 1, "memoized before invalidation");
        state.attach(List.of(new Attachment("fixture", biome, 0, features.getFirst(), "fixture-policy")));
        check(state.settings(biome).hasFeature(features.getFirst().value()), "attached feature visible");
        check("fixture-policy".equals(state.identity(features.getFirst().value())), "attachment identity");
        fixture.changed = true;
        state.refresh();
        check(fixture.builds.get() == 1, "refresh stays lazy");
        var order = state.order().get();
        check(fixture.builds.get() == 2, "original cache rebuilt");
        check(state.settings(biome).hasFeature(features.get(1).value()), "modified native settings visible");
        check(state.settings(biome).hasFeature(features.getFirst().value()), "attachment survives refresh");
        check(order.getFirst().features().getFirst() == features.get(1).value(), "native index precedes attachment");
        boolean rejected = false;
        try {
            state.attach(List.of(new Attachment("again", biome, 0, features.getFirst(), "fixture-policy")));
        }
        catch (IllegalStateException expected) {
            rejected = true;
        }

        check(rejected, "second nonempty attachment rejected");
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

    static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
