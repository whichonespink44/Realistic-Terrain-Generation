package com.whichonespink.rtg.biome;

import java.util.function.Function;
import java.util.function.Supplier;

import com.google.common.base.Suppliers;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.terrain.ProfileSignals;

/**
 * Selects a small biome palette for the profile-based terrain mode.
 *
 * <p>It starts with the wrapped biome source's choice, then uses the shared profile signals and nominal
 * terrain height to select plains, forest or peaks. Ocean and coast choices are generally retained,
 * though peak candidates there become forest. The recognised cave biomes are retained sufficiently far
 * below nominal terrain. Complete terrain uses BiomePlacement instead of this selector.
 *
 * <p>Query coordinates are Minecraft's quart coordinates. Horizontal climate and depth samples use
 * block coordinates at Y=128. The four palette holders are resolved lazily through RtgBiomeSource and
 * memoised for this selector, so the intended registry lookup must be available before its first query.
 */
final class ProfileBiomeSelection {

    /**
     * Registry holders resolved together on the selector's first query and retained for its lifetime.
     */
    private record Palette(Holder<Biome> plains, Holder<Biome> forest, Holder<Biome> jagged, Holder<Biome> stony) {

    }

    private final Function<ResourceKey<Biome>, Holder<Biome>> lookup;
    private final Supplier<Palette> palette = Suppliers.memoize(this::resolvePalette);

    ProfileBiomeSelection(Function<ResourceKey<Biome>, Holder<Biome>> lookup) {

        this.lookup = lookup;
    }

    private Palette resolvePalette() {

        return new Palette(lookup.apply(Biomes.PLAINS), lookup.apply(Biomes.FOREST),
            lookup.apply(Biomes.JAGGED_PEAKS), lookup.apply(Biomes.STONY_PEAKS));
    }

    Holder<Biome> choose(BiomeSource fallback, int x, int y, int z, Climate.Sampler sampler) {

        var old = fallback.getNoiseBiome(x, y, z, sampler);
        var palette = this.palette.get();
        var at = new DensityFunction.SinglePointContext(QuartPos.toBlock(x), 128, QuartPos.toBlock(z));
        double c = sampler.continentalness().compute(at), e = sampler.erosion().compute(at);
        double nominalY = 128 + 128 * sampler.depth().compute(at);

        // Preserve native ocean/coast choices and underground biome candidates. The height check
        // avoids assigning inland/peak labels where the ocean blend still dominates physical land.
        if (c <= .05 || nominalY < 72) {
            if (old.is(Biomes.JAGGED_PEAKS) || old.is(Biomes.STONY_PEAKS) || old.is(Biomes.FROZEN_PEAKS)) {
                return palette.forest;
            }

            return old;
        }

        if (QuartPos.toBlock(y) < nominalY - 32 && (old.is(Biomes.LUSH_CAVES) || old.is(
            Biomes.DRIPSTONE_CAVES) || old.is(Biomes.DEEP_DARK))) {
            return old;
        }

        if (ProfileSignals.lowland(e) >= .85 && nominalY <= 115) {
            return palette.plains;
        }

        if (ProfileSignals.mountain(e) >= .65 && nominalY >= 155) {
            return sampler.temperature().compute(at) < .05 ? palette.jagged : palette.stony;
        }

        return palette.forest;
    }
}
