package com.whichonespink.rtg.generation;

import java.io.IOException;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.platform.RtgServerLifecycle;

/**
 * Binds biome holders and applies resolved world-layout settings when an RTG overworld loads.
 * Only noise-based generators with recognised RTG settings and an RtgBiomeSource enter this callback.
 *
 * <p>WorldSettingsSnapshot supplies live authoring settings when already bound, or startup baseline settings
 * otherwise. Complete-mode bundled worlds also receive the biome climate overrides. Settings read failures
 * abort setup rather than allowing generation to continue with an unintended layout.
 */
public final class WorldGenerationSetup {

    public static void register() {

        RtgServerLifecycle.levelLoaded(WorldGenerationSetup::load);
    }

    private static void load(MinecraftServer server, ServerLevel level) {

        if (!level.dimension().equals(Level.OVERWORLD)
            || !(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)
            || !GenerationIdentity.rtg(generator.generatorSettings())
            || !(generator.getBiomeSource() instanceof RtgBiomeSource source)) {
            return;
        }

        try {
            source.bindBiomes(server.registryAccess().lookupOrThrow(Registries.BIOME));
            var tuning = WorldSettingsSnapshot.applied(server);
            source.applyWorldSettings(tuning.world());
            if (GenerationIdentity.bundled(generator) && tuning.complete()) {
                BiomeClimateOverrides.apply(server.registryAccess().lookupOrThrow(Registries.BIOME));
            }
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot read applied RTG world settings", exception);
        }
    }

    private WorldGenerationSetup() {

    }
}
