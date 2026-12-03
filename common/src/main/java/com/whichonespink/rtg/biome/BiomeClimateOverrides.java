package com.whichonespink.rtg.biome;

import java.util.List;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;

/**
 * Adjusts the registered temperatures of the vanilla biomes used as RTG's temperate uplands.
 *
 * <p>WorldGenerationSetup applies these overrides for bundled complete-terrain worlds. The listed
 * biomes receive a warmer base temperature while keeping their precipitation flag, temperature modifier
 * and downfall. Workbench uses the same biome list and temperature when writing its terrain pack.
 *
 * <p>The accessor updates the Biome objects in the supplied registry. It doesn't clone them or change
 * the climate noise used to select biomes. Any consumer of those same registered objects sees the override.
 */
public final class BiomeClimateOverrides {

    public static final List<String> TEMPERATE_UPLANDS = List.of(
        "windswept_hills", "windswept_gravelly_hills", "windswept_forest",
        "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "stony_shore");

    // At normal Overworld sea level, remains above the snow threshold through Y319.
    // Preserve the precipitation flag so warming a biome doesn't disable its rain.
    public static final double TEMPERATE_TEMPERATURE = .5;

    public static void apply(HolderGetter<Biome> registry) {

        for (String name : TEMPERATE_UPLANDS) {
            var biome = registry.getOrThrow(ResourceKey.create(Registries.BIOME,
                Identifier.withDefaultNamespace(name))).value();
            var access = (BiomeColoursAccessor) (Object) biome;
            var old = access.rtg$climate();
            access.rtg$climate(new Biome.ClimateSettings(old.hasPrecipitation(),
                (float) TEMPERATE_TEMPERATURE, old.temperatureModifier(), old.downfall()));
        }
    }

    private BiomeClimateOverrides() {

    }
}
