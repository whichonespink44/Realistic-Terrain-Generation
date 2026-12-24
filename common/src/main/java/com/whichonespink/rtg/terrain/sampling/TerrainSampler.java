package com.whichonespink.rtg.terrain.sampling;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.compat.terrablender.TerraBlenderSurfaces;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.terrain.TerrainCompilation;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.noise.DuneDensity;
import com.whichonespink.rtg.terrain.noise.OpenSimplexDensity;

/**
 * Samples terrain and biome results for previews and diagnostics without requesting world chunks.
 *
 * <p>Each instance creates a NoiseBasedChunkGenerator and seeded RandomState. It can compile authoring
 * settings through TerrainCompilation or use supplied generator settings. The optional function override
 * changes the fresh compiled recipe before decoding. Diagnostic methods expose climate and density
 * signals, nominal height, base-terrain height and the selected biome.
 *
 * <p>Nominal height comes from the depth function. The height method instead asks the generator for the
 * top of solid base terrain, excluding fluids and later decoration. The sampling height range is fixed
 * to the Overworld range represented by this helper.
 *
 * <p>Preview generators use a separate RTG biome source so single-biome edits stay local.
 * TerraBlender surface integration is applied to the supplied settings.
 */
public final class TerrainSampler {

    private final NoiseBasedChunkGenerator generator;
    private final RandomState random;
    private final Map<String, OpenSimplexDensity> simplex;
    private final HolderLookup.Provider provider;
    private final DuneDensity dune;
    private final LevelHeightAccessor height = new LevelHeightAccessor() {
        public int getMinY() {

            return -64;
        }

        public int getHeight() {

            return 384;
        }
    };

    public TerrainSampler(RegistryAccess registries, BiomeSource biomes, long seed,
                          GenerationSettings tuning) throws Exception {

        this(registries, biomes, seed, tuning, functions -> {
        });
    }

    /**
     * Applies the diagnostic override to a fresh function map before compilation. The override
     * doesn't edit saved recipes or install replacements in the live registries.
     */
    public TerrainSampler(RegistryAccess registries, BiomeSource biomes, long seed, GenerationSettings tuning,
                          Consumer<Map<String, JsonElement>> override) throws Exception {

        var compiled = TerrainCompilation.compile(registries, tuning, override);
        this.provider = compiled.provider();
        var settings = compiled.settings();
        var holder = Holder.direct(settings);
        var source = previewSource(registries, biomes, holder, seed);
        source.applyWorldSettings(tuning.world());
        generator = new NoiseBasedChunkGenerator(source, holder);
        random = RandomState.create(settings, compiled.noises(), seed);
        simplex = findSimplex(random);
        dune = findDune(random);
    }

    /**
     * Creates separate seeded noise state from supplied generator settings.
     */
    public TerrainSampler(RegistryAccess registries, BiomeSource biomes, long seed, NoiseGeneratorSettings settings) {

        provider = registries;
        var holder = Holder.direct(settings);
        generator = new NoiseBasedChunkGenerator(previewSource(registries, biomes, holder, seed), holder);
        random = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), seed);
        simplex = findSimplex(random);
        dune = findDune(random);
    }

    private static RtgBiomeSource previewSource(RegistryAccess registries, BiomeSource biomes,
                                                 Holder<NoiseGeneratorSettings> settings, long seed) {

        var registry = registries.lookupOrThrow(Registries.BIOME);
        TerraBlenderSurfaces.apply(settings.value(), registry);
        var source = new RtgBiomeSource(biomes, settings);
        source.bindPlacement(source.placementDefinitions(), registry, seed);

        return source;
    }

    private static DuneDensity findDune(RandomState state) {

        var found = new DuneDensity[1];
        state.router().depth().mapAll(densityFunction -> {
            if (densityFunction instanceof DuneDensity d) {
                found[0] = d;
            }

            return densityFunction;
        });
        return found[0];
    }

    private static Map<String, OpenSimplexDensity> findSimplex(RandomState state) {

        var found = new TreeMap<String, OpenSimplexDensity>();
        state.router().depth().mapAll(densityFunction -> {
            if (densityFunction instanceof OpenSimplexDensity n) {
                for (var family : SimplexTuning.Family.values()) {
                    if (n.salt() == family.salt) {
                        found.put(
                            family == SimplexTuning.Family.LOWLANDS ? "opensimplex2s_lowland_noise" : "opensimplex2s_" + family.id() + "_noise",
                            n);
                    }
                }
            }

            return densityFunction;
        });
        return Collections.unmodifiableMap(found);
    }

    public RegistryOps<JsonElement> ops() {

        return RegistryOps.create(JsonOps.INSTANCE, provider);
    }

    public NoiseBasedChunkGenerator generator() {

        return generator;
    }

    public RandomState random() {

        return random;
    }

    public String biome(int x, int y, int z) {

        return generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
            QuartPos.fromBlock(z), random.sampler()).unwrapKey().map(k -> k.identifier().toString()).orElse(
            "unregistered");
    }

    public Map<String, Double> signals(int x, int y, int z) {

        var r = random.router();
        var c = new DensityFunction.SinglePointContext(x, y, z);
        var out = new LinkedHashMap<String, Double>();
        out.put("temperature", r.temperature().compute(c));
        out.put("humidity", r.vegetation().compute(c));
        out.put("continentality", r.continents().compute(c));
        var riverSignals = TerrainSignals.sample(random.sampler(), x, z);
        out.put("river_corridor_signal", riverSignals.river());
        out.put("lake_noise", riverSignals.lake());
        out.put("lake_influence", TerrainMasks.lakeStrength(riverSignals));
        out.put("erosion", r.erosion().compute(c));
        out.put("weirdness", r.ridges().compute(c));
        out.put("depth", r.depth().compute(c));
        out.put("preliminary_surface_level", r.preliminarySurfaceLevel().compute(c));
        out.put("final_density", r.finalDensity().compute(c));
        out.put("aquifer_barrier", r.barrierNoise().compute(c));
        out.put("aquifer_floodedness", r.fluidLevelFloodednessNoise().compute(c));
        out.put("aquifer_spread", r.fluidLevelSpreadNoise().compute(c));
        out.put("lava", r.lavaNoise().compute(c));
        out.put("vein_toggle", r.veinToggle().compute(c));
        out.put("vein_ridged", r.veinRidged().compute(c));
        out.put("vein_gap", r.veinGap().compute(c));
        simplex.forEach((name, noise) -> out.put(name, noise.compute(c)));
        if (dune != null) {
            out.put("dune_raw_normalized", dune.compute(c));
            out.put("dune_nominal_spacing_blocks", dune.scale());
        }

        out.put("final_nominal_height",
            128 + 128 * r.depth().compute(new DensityFunction.SinglePointContext(x, 128, z)));
        return out;
    }

    /**
     * Returns the top face of the highest solid base-terrain block. Fluids and later decoration
     * aren't included.
     */
    public int height(int x, int z) {

        return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
    }
}
