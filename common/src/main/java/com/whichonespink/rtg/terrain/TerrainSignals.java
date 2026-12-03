package com.whichonespink.rtg.terrain;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Geographic noise values at a horizontal position, used to evaluate terrain masks and select biomes.
 *
 * <p>The abbreviated components are continentalness ({@code c}), erosion ({@code e}), temperature
 * ({@code t}), humidity ({@code h}) and weirdness ({@code w}). These are noise values, not block heights
 * or biome IDs. River and lake signals are separate inputs so freshwater geography can vary independently
 * of the ridge shapes carried by weirdness.
 *
 * <p>{@link #sample} takes block X/Z coordinates and samples the climate functions at Y=128. When the
 * sampler carries {@link RiverRouting}, it reads RTG's river and lake signals from that wrapper.
 * Otherwise it uses weirdness for rivers and zero for lakes. Sampling doesn't inspect generated blocks.
 */
public record TerrainSignals(double c, double e, double t, double h, double w, double river, double lake) {

    public TerrainSignals(double c, double e, double t, double h, double w) {

        this(c, e, t, h, w, w, 0);
    }

    public TerrainSignals(double c, double e, double t, double h, double w, double river) {

        this(c, e, t, h, w, river, 0);
    }

    public static TerrainSignals sample(Climate.Sampler sampler, int x, int z) {

        var p = new DensityFunction.SinglePointContext(x, 128, z);
        double weirdness = sampler.weirdness().compute(p);
        double continentalness = sampler.continentalness().compute(p);
        double erosion = sampler.erosion().compute(p);
        double temperature = sampler.temperature().compute(p);
        double humidity = sampler.humidity().compute(p);
        double river = weirdness;
        if (sampler.weirdness() instanceof RiverRouting routing) {
            river = routing.river().compute(p);
        }

        double lake = 0;
        if (sampler.weirdness() instanceof RiverRouting routing) {
            lake = routing.lake().compute(p);
        }

        return new TerrainSignals(continentalness, erosion, temperature, humidity, weirdness, river, lake);
    }
}
