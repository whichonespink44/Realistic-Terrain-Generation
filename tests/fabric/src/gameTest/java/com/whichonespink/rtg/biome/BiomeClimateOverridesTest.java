package com.whichonespink.rtg.biome;

import java.util.LinkedHashMap;
import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;

/**
 * Checks that the upland climate override changes only its intended biome temperatures.
 *
 * <p>The GameTest uses the live biome registry and varied climate fixtures to detect changes to
 * precipitation, modifiers or downfall. Original climate settings are restored after the check,
 * so later tests don't inherit the fixture mutations.</p>
 */
public final class BiomeClimateOverridesTest {

    @GameTest
    public void temperatureOnly(GameTestHelper test) {

        var expected = List.of("windswept_hills", "windswept_gravelly_hills", "windswept_forest",
            "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "stony_shore");
        test.assertTrue(BiomeClimateOverrides.TEMPERATE_UPLANDS.equals(expected), "Exact climate override targets");
        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var originals = new LinkedHashMap<BiomeColoursAccessor, Biome.ClimateSettings>();
        for (var holder : registry.listElements().toList()) {
            var access = (BiomeColoursAccessor) (Object) holder.value();
            originals.put(access, access.rtg$climate());
        }

        try {
            int index = 0;
            for (String name : expected) {
                var biome = registry.getOrThrow(ResourceKey.create(Registries.BIOME,
                    Identifier.withDefaultNamespace(name))).value();
                var access = (BiomeColoursAccessor) (Object) biome;
                var modifier = Biome.TemperatureModifier.NONE;
                if (index % 2 == 0) {
                    modifier = Biome.TemperatureModifier.FROZEN;
                }

                access.rtg$climate(new Biome.ClimateSettings(index % 2 == 0, -.25F, modifier, index * .1F));
                index++;
            }

            var before = new LinkedHashMap<BiomeColoursAccessor, Biome.ClimateSettings>();
            for (var access : originals.keySet()) {
                before.put(access, access.rtg$climate());
            }

            BiomeClimateOverrides.apply(registry);
            for (var holder : registry.listElements().toList()) {
                var access = (BiomeColoursAccessor) (Object) holder.value();
                var old = before.get(access);
                var actual = access.rtg$climate();
                if (expected.contains(holder.key().identifier().getPath())) {
                    var wanted = new Biome.ClimateSettings(old.hasPrecipitation(), .5F,
                        old.temperatureModifier(), old.downfall());
                    test.assertTrue(actual.equals(wanted), "Only temperature changes for " + holder.key());
                }
                else {
                    test.assertTrue(actual == old, "Other climates are untouched: " + holder.key());
                }
            }

            BiomeClimateOverrides.apply(registry);
            for (String name : expected) {
                var biome = registry.getOrThrow(ResourceKey.create(Registries.BIOME,
                    Identifier.withDefaultNamespace(name))).value();
                test.assertTrue(((BiomeColoursAccessor) (Object) biome).rtg$climate().temperature() == .5F,
                    "Repeated application retains temperature");
            }
        }
        finally {
            for (var entry : originals.entrySet()) {
                entry.getKey().rtg$climate(entry.getValue());
            }
        }

        test.succeed();
    }

}
