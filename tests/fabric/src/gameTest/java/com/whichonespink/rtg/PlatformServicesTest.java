package com.whichonespink.rtg;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.api.decoration.DecorationContributor;
import com.whichonespink.rtg.api.definition.DefinitionContributor;
import com.whichonespink.rtg.biome.placement.definition.PlacementIntegration;
import com.whichonespink.rtg.platform.Contributor;
import com.whichonespink.rtg.platform.RtgContributors;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.platform.RtgServerLifecycle;
import com.whichonespink.rtgtest.depth.OceanDepthServerChecks;

/**
 * Checks platform discovery, metadata and lifecycle equivalence inside the running Fabric loader.
 */
public final class PlatformServicesTest implements ModInitializer {

    private static Event observed;
    private static int startingCount;
    private static int startedCount;
    private static int levelCount;

    @Override
    public void onInitialize() {

        OceanDepthServerChecks.register();
        RtgServerLifecycle.starting(PlatformServicesTest::starting);
        ServerLifecycleEvents.SERVER_STARTING.register(PlatformServicesTest::checkStarting);
        RtgServerLifecycle.levelLoaded(PlatformServicesTest::levelLoaded);
        ServerLevelEvents.LOAD.register(PlatformServicesTest::checkLevel);
        RtgServerLifecycle.started(PlatformServicesTest::started);
        ServerLifecycleEvents.SERVER_STARTED.register(PlatformServicesTest::checkStarted);
        RtgServerLifecycle.stopped(PlatformServicesTest::stopped);
        ServerLifecycleEvents.SERVER_STOPPED.register(PlatformServicesTest::checkStopped);
    }

    private static void starting(MinecraftServer server) {

        startingCount++;
        startedCount = 0;
        levelCount = 0;
        observed = new Event("starting", server, null, Thread.currentThread());
    }

    private static void checkStarting(MinecraftServer server) {

        checkEvent("starting", server, null);
    }

    private static void levelLoaded(MinecraftServer server, ServerLevel level) {

        if (startingCount == 0 || startedCount != 0) {
            throw new AssertionError("Level load must remain between starting and started");
        }

        levelCount++;
        observed = new Event("level", server, level, Thread.currentThread());
    }

    private static void checkLevel(MinecraftServer server, ServerLevel level) {

        checkEvent("level", server, level);
    }

    private static void started(MinecraftServer server) {

        if (levelCount == 0) {
            throw new AssertionError("Started callback must follow level loading");
        }

        startedCount++;
        observed = new Event("started", server, null, Thread.currentThread());
    }

    private static void checkStarted(MinecraftServer server) {

        checkEvent("started", server, null);
    }

    private static void stopped(MinecraftServer server) {

        observed = new Event("stopped", server, null, Thread.currentThread());
    }

    private static void checkStopped(MinecraftServer server) {

        checkEvent("stopped", server, null);
        observed = null;
        Rtg.LOGGER.info("RTG lifecycle callback checks passed through server stop");
    }

    private static void checkEvent(String phase, MinecraftServer server, ServerLevel level) {

        var expected = new Event(phase, server, level, Thread.currentThread());
        if (!expected.equals(observed)) {
            throw new AssertionError("Lifecycle phase, arguments, thread or registration order changed: " + phase);
        }
    }

    private record Event(String phase, MinecraftServer server, ServerLevel level, Thread thread) {

    }

    @GameTest
    public void loaderValues(GameTestHelper test) {

        test.assertTrue(startingCount > 0 && startedCount == 1 && levelCount > 0,
            "Lifecycle callbacks ran once per event before tests began");
        var loader = FabricLoader.getInstance();
        test.assertTrue(RtgPlatform.getConfigDir().equals(loader.getConfigDir()), "Config directory unchanged");
        test.assertTrue(RtgPlatform.getGameDir().equals(loader.getGameDir()), "Game directory unchanged");
        test.assertTrue(RtgPlatform.isDevelopmentEnvironment() == loader.isDevelopmentEnvironment(),
            "Development guard unchanged");
        for (var container : loader.getAllMods()) {
            var metadata = container.getMetadata();
            var info = RtgPlatform.getModInfo(metadata.getId()).orElseThrow();
            test.assertTrue(RtgPlatform.isModLoaded(metadata.getId()), "Installed mod remains visible");
            test.assertTrue(info.name().equals(metadata.getName()), "Display name unchanged");
            test.assertTrue(info.version().equals(metadata.getVersion().getFriendlyString()), "Version unchanged");
        }

        String missing = "rtg_missing_platform_fixture";
        test.assertTrue(!loader.isModLoaded(missing), "Fixture ID isn't installed");
        test.assertTrue(!RtgPlatform.isModLoaded(missing), "Absent mod remains absent");
        test.assertTrue(RtgPlatform.getModInfo(missing).isEmpty(), "Absent metadata keeps caller fallbacks");
        compareContributors(test, "rtg-placement", PlacementIntegration.class);
        compareContributors(test, "rtg-decorations", DecorationContributor.class);
        compareContributors(test, "rtg-definitions", DefinitionContributor.class);
        compareContributors(test, "rtg-missing-contributors", Runnable.class);
        var calls = new AtomicInteger();
        var lazy = new Contributor<>("fixture", calls::incrementAndGet);
        test.assertTrue(calls.get() == 0, "Creating a handle doesn't create its entrypoint");
        test.assertTrue(lazy.getEntrypoint() == 1 && lazy.getEntrypoint() == 2,
            "Handle delegates each request without adding a cache");
        var packs = test.getLevel().getServer().getPackRepository();
        test.assertTrue(!packs.getAvailableIds().contains("rtg:approved_baseline"),
            "Retired baseline pack is absent");
        var settings = test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS);
        settings.getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Rtg.id("baseline_v1/terrain")));
        test.assertTrue(settings.get(ResourceKey.create(Registries.NOISE_SETTINGS, Rtg.id("terrain"))).isEmpty(),
            "Retired noise settings are absent");
        test.succeed();
    }

    private static <T> void compareContributors(GameTestHelper test, String key, Class<T> type) {

        var expected = FabricLoader.getInstance().getEntrypointContainers(key, type);
        var actual = RtgContributors.discover(key, type);
        test.assertTrue(actual.size() == expected.size(), "Contributor count unchanged for " + key);
        for (int index = 0; index < actual.size(); index++) {
            var container = expected.get(index);
            var entry = actual.get(index);
            test.assertTrue(entry.providerId().equals(container.getProvider().getMetadata().getId()),
                "Contributor discovery order and IDs unchanged");
            test.assertTrue(entry.getEntrypoint() == container.getEntrypoint(),
                "Fabric retains ownership of contributor instances");
        }
    }
}
