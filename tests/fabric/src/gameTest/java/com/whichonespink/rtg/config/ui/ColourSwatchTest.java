package com.whichonespink.rtg.config.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biomes;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.config.ColourSettings;

/**
 * Checks that native colour swatches remain native while a cosmetic config preview is active.
 *
 * <p>Uses a connected client's plains biome to compare all seven colour fields before and during preview, and
 * checks custom swatches against the draft. Preview state is cleared even if an assertion fails.
 */
public final class ColourSwatchTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(ColourSwatchTest::checkNative);
        System.out.println("SMOKE PASS: native swatches ignore cosmetic preview for all seven colour fields");
    }

    private static void checkNative(Minecraft client) {

        var root = new JsonObject();
        var biomes = new JsonObject();
        var plains = new JsonObject();
        root.add("biomes", biomes);
        biomes.add("minecraft:plains", plains);
        for (var field : BiomeColourSettings.Field.values()) {
            plains.addProperty(field.key(), "NATIVE");
        }

        var nativeRules = ColourSettings.decode(root, "test", new ArrayList<>());
        var scope = List.of("biomes", "minecraft:plains");
        var ids = List.of("minecraft:plains");
        var expected = new EnumMap<BiomeColourSettings.Field, Integer>(BiomeColourSettings.Field.class);
        for (var field : BiomeColourSettings.Field.values()) {
            var swatch = ColourSwatchResolver.resolve(client, scope, ids, nativeRules, field);
            require(swatch.rgb() != null, "Registered native biome has a colour for " + field);
            expected.put(field, swatch.rgb());
        }

        var biome = client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
            .getOrThrow(Biomes.PLAINS).value();
        require(expected.get(BiomeColourSettings.Field.WATER) == BiomeColours.nativeColours(biome).effects().waterColor(),
            "Native water swatch matches the captured biome colour");
        for (var field : BiomeColourSettings.Field.values()) {
            plains.addProperty(field.key(), "#010203");
        }

        try {
            BiomeColourClient.previewConfig(ColourSettings.decode(root, "test", new ArrayList<>()));
            require((biome.getSpecialEffects().waterColor() & 0xffffff) == 0x010203, "Preview actually recoloured the biome");
            for (var field : BiomeColourSettings.Field.values()) {
                var swatch = ColourSwatchResolver.resolve(client, scope, ids, nativeRules, field);
                require(expected.get(field).equals(swatch.rgb()), "Preview does not contaminate native " + field);
                var custom = ColourSwatchResolver.resolve(client, scope, ids,
                    ColourSettings.decode(root, "test", new ArrayList<>()), field);
                require(custom.rgb() == 0x010203, "Custom swatch matches the draft for " + field);
            }
        }
        finally {
            BiomeColourClient.clearConfigPreview();
        }
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
