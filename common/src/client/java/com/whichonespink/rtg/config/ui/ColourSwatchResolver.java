package com.whichonespink.rtg.config.ui;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;

/**
 * Resolves an editor swatch and its inheritance label from the draft and active colour palette.
 *
 * <p>Explicit colours come from the palette shared with BiomeColourClient. Native colours are sampled
 * from saved biome effects using a detached biome, so an active cosmetic preview can't become the new
 * native sample. Global and mod scopes use a representative biome when a native sample is needed.
 *
 * <p>A missing connection or biome can leave the RGB value unknown. The row renders that result as a
 * checkerboard. Swatch tooltips identify inherited sources, while native and custom colours have none.
 */
final class ColourSwatchResolver {

    private final Minecraft minecraft;
    private final List<String> scope;
    private final List<String> biomes;
    private Integer effective;
    private String source;
    private String inheritedSource;

    private ColourSwatchResolver(Minecraft minecraft, List<String> scope, List<String> biomes) {

        this.minecraft = minecraft;
        this.scope = scope;
        this.biomes = biomes;
    }

    static Swatch resolve(Minecraft minecraft, List<String> scope, List<String> biomes,
                          ColourOverrides colours, BiomeColourSettings.Field field) {

        return new ColourSwatchResolver(minecraft, scope, biomes).resolve(colours, field);
    }

    record Swatch(Integer rgb, String source, String inheritedSource) {

    }

    private Swatch resolve(ColourOverrides colours, BiomeColourSettings.Field field) {

        String biome = "minecraft:plains";
        if (scope.getFirst().equals("biomes")) {
            biome = scope.getLast();
        }
        else if (scope.getFirst().equals("namespaces")) {
            biome = scope.getLast() + ":__representative__";
        }
        else {
            biome = "__global__:__representative__";
        }

        int water = BiomeColourSettings.STANDARD_WATER;
        var connection = minecraft.getConnection();
        if (connection != null && scope.getFirst().equals("biomes")) {
            for (var holder : connection.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
                if (holder.key().identifier().toString().equals(biome)) {
                    water = BiomeColours.baseEffects(holder.value()).waterColor();
                    break;
                }
            }
        }

        var palette = BiomeColourClient.configPalette(colours);
        var resolved = palette.resolve(biome, field, water);
        if (scope.size() == 1) {
            resolved = palette.resolveGlobal(field);
        }

        inheritedSource = inheritanceSource(palette.local(), biome, field, false);
        if (inheritedSource == null) {
            inheritedSource = inheritanceSource(palette.server(), biome, field, true);
        }

        if (inheritedSource == null) {
            inheritedSource = "swatch_rtg_default";
        }

        effective = resolved.rgb();
        source = resolved.source();
        if (effective == null) {
            sampleNative(field);
        }

        return new Swatch(effective, source, inheritedSource);
    }

    private void sampleNative(BiomeColourSettings.Field field) {

        var connection = minecraft.getConnection();
        String sample = "minecraft:plains";
        if (minecraft.level != null && minecraft.player != null) {
            sample = minecraft.level.getBiome(minecraft.player.blockPosition()).unwrapKey()
                .orElseThrow().identifier().toString();
        }

        if (scope.getFirst().equals("biomes")) {
            sample = scope.getLast();
        }
        else if (scope.getFirst().equals("namespaces") && !sample.startsWith(scope.getLast() + ":")) {
            sample = "";
            for (String id : biomes) {
                if (id.startsWith(scope.getLast() + ":")) {
                    sample = id;
                    break;
                }
            }
        }

        if (connection == null) {
            source += " / " + label("sample_unavailable").getString();
            return;
        }

        for (var holder : connection.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
            if (!holder.key().identifier().toString().equals(sample)) {
                continue;
            }

            var biome = holder.value();
            var original = BiomeColours.nativeColours(biome);
            var climate = ((BiomeColoursAccessor) (Object) biome).rtg$climate();

            // A detached biome avoids sampling the active cosmetic preview.
            var nativeBiome = new Biome.BiomeBuilder().hasPrecipitation(climate.hasPrecipitation())
                .temperature(climate.temperature()).temperatureAdjustment(climate.temperatureModifier())
                .downfall(climate.downfall()).specialEffects(original.effects())
                .mobSpawnSettings(biome.getMobSettings()).generationSettings(biome.getGenerationSettings()).build();
            double x = 0;
            double z = 0;
            if (minecraft.player != null) {
                x = minecraft.player.getX();
                z = minecraft.player.getZ();
            }

            effective = switch (field) {
                case WATER -> original.effects().waterColor();
                case GRASS -> nativeBiome.getGrassColor(x, z);
                case FOLIAGE -> nativeBiome.getFoliageColor();
                case DRY_FOLIAGE -> nativeBiome.getDryFoliageColor();
                case SKY -> attributeColour(original, EnvironmentAttributes.SKY_COLOR);
                case FOG -> attributeColour(original, EnvironmentAttributes.FOG_COLOR);
                case WATER_FOG -> attributeColour(original, EnvironmentAttributes.WATER_FOG_COLOR);
            };
            source += " / " + label("sample").getString() + ": " + ColourBiomeCatalogue.biomeName(sample);
            return;
        }

        source += " / " + label("sample_unavailable").getString();
    }

    private int attributeColour(BiomeColours.NativeColours original, EnvironmentAttribute<Integer> attribute) {

        return original.attributes().applyModifier(attribute, attribute.defaultValue());
    }

    private String inheritanceSource(ColourOverrides overrides, String biome, BiomeColourSettings.Field field,
                                     boolean server) {

        if (scope.size() > 1) {
            var biomeOverride = overrides.biomes().get(biome);
            if (biomeOverride != null && biomeOverride.colours().containsKey(field.key())) {
                return server ? "swatch_server_biome_default" : "swatch_biome_default";
            }

            String namespace = biome.substring(0, biome.indexOf(':'));
            var modOverride = overrides.namespaces().get(namespace);
            if (modOverride != null && modOverride.colours().containsKey(field.key())) {
                return server ? "swatch_server_mod_default" : "swatch_mod_default";
            }
        }

        if (overrides.global().colours().containsKey(field.key())) {
            return server ? "swatch_server_global_default" : "swatch_global_default";
        }

        return null;
    }

    static Component tooltip(String rule, String inheritedSource) {

        if (rule.equalsIgnoreCase("INHERIT")) {
            return label(inheritedSource);
        }

        if (rule.equalsIgnoreCase("GLOBAL")) {
            return label("swatch_global_default");
        }

        return null;
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config.colour." + key);
    }
}
