package com.whichonespink.rtg.forge.test;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.compat.terrablender.TerraBlenderSurfaces;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Checks installed BOP contributions and TerraBlender surfaces in a live Forge RTG world.
 */
public final class ForgeBopTest {

    public static void run(MinecraftServer server) {

        if (!RtgPlatform.isModLoaded("biomesoplenty")) {
            ForgeStartupTest.require(!Boolean.getBoolean("rtg.test.requireBop"), "Required BOP mod loaded");
            return;
        }

        ForgeStartupTest.require(RtgPlatform.isModLoaded("terrablender"), "TerraBlender loaded");
        var level = server.overworld();
        var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var source = generator.getBiomeSource();
        long contributed = 0;
        for (var biome : source.possibleBiomes()) {
            if (bop(biome)) {
                contributed++;
            }
        }

        ForgeStartupTest.require(contributed > 0, "BOP biomes included in RTG source");
        var settings = generator.generatorSettings().value();
        Object rule = settings.surfaceRule();
        try {
            var type = Class.forName("terrablender.worldgen.surface.NamespacedSurfaceRuleSource");
            ForgeStartupTest.require(type.isInstance(rule), "TerraBlender namespace dispatch installed");
            var rules = (Map<?, ?>) type.getMethod("sources").invoke(rule);
            Object base = type.getMethod("base").invoke(rule);
            ForgeStartupTest.require(rules.get("minecraft") == base, "RTG vanilla surface preserved");
            ForgeStartupTest.require(rules.containsKey("biomesoplenty"), "BOP surface branch installed");
            ForgeStartupTest.require(!type.isInstance(base), "surface dispatcher not nested");
            TerraBlenderSurfaces.apply(settings, server.registryAccess().lookupOrThrow(Registries.BIOME));
            ForgeStartupTest.require(settings.surfaceRule() == rule, "surface binding idempotent");
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("TerraBlender surface contract", exception);
        }

        Set<String> sampled = new TreeSet<>();
        var sampler = level.getChunkSource().randomState().sampler();
        int generated = 0;
        for (int x = -1024; x <= 1024; x += 128) {
            for (int z = -1024; z <= 1024; z += 128) {
                var biome = source.getNoiseBiome(x, 24, z, sampler);
                if (bop(biome)) {
                    String id = biome.unwrapKey().orElseThrow().identifier().toString();
                    if (sampled.add(id) && generated < 3) {
                        level.getChunk(x >> 2, z >> 2);
                        generated++;
                    }
                }
            }
        }

        ForgeStartupTest.require(!sampled.isEmpty() && generated > 0, "BOP biomes selected and chunks generated");
        Rtg.LOGGER.info("FORGE BOP PASS: {} possible BOP biomes, {} sampled types, {} generated chunks: {}",
            contributed, sampled.size(), generated, sampled);
    }

    private static boolean bop(Holder<Biome> biome) {

        return biome.unwrapKey().orElseThrow().identifier().getNamespace().equals("biomesoplenty");
    }

    private ForgeBopTest() {

    }
}
