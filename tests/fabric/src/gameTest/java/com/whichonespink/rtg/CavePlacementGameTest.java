package com.whichonespink.rtg;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.gametest.framework.GameTestHelper;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitionBuilder;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.biomesoplenty.BopPlacementIntegration;

/**
 * Checks optional Biomes O' Plenty cave choices against the vanilla cave catalogues.
 *
 * <p>Builds definitions with and without the mod contribution, then samples region keys to check that suitable
 * habitats retain both choices and unsuitable habitats keep their native cave biome.
 */
public final class CavePlacementGameTest {

    private static boolean withoutMods(String id) {

        return false;
    }

    private static boolean withBop(String id) {

        return id.equals("biomesoplenty");
    }

    private record Context(double humidity, double continentalness, long regionKey) implements PlacementContext {

        @Override
        public double value(Signal signal) {

            return switch (signal) {
                case HUMIDITY -> humidity;
                case CONTINENTALNESS -> continentalness;
                default -> throw new IllegalArgumentException("Unexpected cave signal: " + signal);
            };
        }
    }

    @GameTest
    public void optionalCaveHabitats(GameTestHelper test) {

        var vanilla = new PlacementDefinitionBuilder(CavePlacementGameTest::withoutMods)
            .contribute("rtg", new BopPlacementIntegration()).build();
        var bop = new PlacementDefinitionBuilder(CavePlacementGameTest::withBop)
            .contribute("rtg", new BopPlacementIntegration()).build();
        checkHabitat(vanilla, bop, "cave_lush_hosts", "lush_caves", "biomesoplenty:glowing_grotto", true);
        checkHabitat(vanilla, bop, "cave_dripstone_hosts", "dripstone_caves", "biomesoplenty:spider_nest", false);
        test.succeed();
    }

    private static void checkHabitat(PlacementDefinitions vanilla, PlacementDefinitions bop, String name,
                                     String original, String variant, boolean humid) {

        if (vanilla.biomeIds().contains(variant) || !bop.biomeIds().contains(variant)) {
            throw new AssertionError("Optional biome registration: " + variant);
        }

        var base = vanilla.definition(name, PlacementCatalogue.class);
        var extended = bop.definition(name, PlacementCatalogue.class);
        Set<String> selected = new HashSet<>();
        for (long region = 0; region < 256; region++) {
            var suitable = new Context(.6, .6, region);
            if (!base.select(suitable).runtimeBiome().equals(original)) {
                throw new AssertionError("Vanilla cave changed: " + name);
            }

            selected.add(extended.select(suitable).runtimeBiome());
            var unsuitable = humid ? new Context(.44, .6, region) : new Context(.6, .44, region);
            if (!extended.select(unsuitable).runtimeBiome().equals(original)) {
                throw new AssertionError("Unsuitable cave replaced: " + name);
            }
        }

        if (!selected.equals(Set.of(original, variant))) {
            throw new AssertionError("Both native and optional caves must retain regions: " + selected);
        }
    }
}
