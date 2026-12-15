package com.whichonespink.rtg.forge.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ServiceLoader;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.platform.PlatformServices;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtgtest.colour.ServerBiomeColourChecks;
import com.whichonespink.rtgtest.depth.OceanDepthServerChecks;

/**
 * Verifies real loader startup in an isolated instance.
 */
@Mod("rtg_forge_smoke")
public final class ForgeStartupTest {

    public ForgeStartupTest() {

        if (System.getProperty("rtg.test.depthStage") != null) {
            OceanDepthServerChecks.register();
            return;
        }

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeStartupClient.register();
        }
        else {
            ServerStartedEvent.BUS.addListener(ForgeStartupTest::started);
        }
    }

    static void checks() {

        int providers = 0;
        for (PlatformServices service : ServiceLoader.load(PlatformServices.class)) {
            require(service.getClass().getSimpleName().equals("ForgePlatformServices"), "Forge platform provider");
            providers++;
        }

        require(providers == 1, "Exactly one platform provider");
        require(RtgPlatform.isModLoaded("rtg"), "RTG mod discovery");
        require(RtgPlatform.isModLoaded("pinklib"), "PinkLib mod discovery");
        require(BuiltInRegistries.BIOME_SOURCE.getValue(Identifier.parse("rtg:workbench_profiles"))
            == RtgBiomeSource.CODEC, "RTG biome-source codec registration");
        require(Files.exists(Path.of("config/rtg")), "Instance config directory");
    }

    private static void started(ServerStartedEvent event) {

        checks();
        require(event.getServer().overworld().getChunkSource().getGenerator().getBiomeSource()
            instanceof RtgBiomeSource, "RTG world preset loaded");
        require(!event.getServer().getPackRepository().getAvailableIds().contains("rtg:approved_baseline"),
            "Retired baseline pack is absent");
        var generator = event.getServer().overworld().getChunkSource().getGenerator();
        require(GenerationIdentity.rtg(generator), "Versioned terrain settings loaded");
        var access = (NativeFeatureAccess) generator;
        var before = access.rtg$featureOrder();
        generator.refreshFeaturesPerStep();
        var after = access.rtg$featureOrder();
        require(before.size() == after.size(), "Refresh retains feature steps");
        for (int step = 0; step < before.size(); step++) {
            require(before.get(step).features().equals(after.get(step).features()), "Refresh retains feature order");
            for (PlacedFeature feature : before.get(step).features()) {
                require(before.get(step).indexMapping().applyAsInt(feature)
                    == after.get(step).indexMapping().applyAsInt(feature), "Refresh retains decoration seed indexes");
            }
        }

        ForgeFeatureOrderChecks.run(event.getServer());
        ForgeClimateTest.run(event.getServer());
        ForgeBopTest.run(event.getServer());
        ServerBiomeColourChecks.run(event.getServer().registryAccess());
        passed();
        event.getServer().halt(false);
    }

    static void passed() {

        try {
            Files.writeString(Path.of("smoke-passed.txt"), "RTG Forge startup passed\n");
        }
        catch (IOException exception) {
            throw new IllegalStateException(exception);
        }

        System.out.println("RTG FORGE STARTUP PASS");
    }

    static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
