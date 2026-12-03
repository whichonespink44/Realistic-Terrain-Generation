package com.whichonespink.rtg.biome.colour;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;

import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.DRY_FOLIAGE;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.FOG;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.FOLIAGE;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.GRASS;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.SKY;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.WATER;
import static com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field.WATER_FOG;

/**
 * Applies a resolved palette to biome effects and environment attributes while retaining their native values.
 *
 * <p>Each application starts from the saved native effects, so reloads and previews don't inherit an earlier
 * tint. Weakly keyed snapshots avoid keeping discarded biomes alive. Restore reinstates the native values and
 * removes the saved entries.
 *
 * <p>The client can install native values received from the server before applying its own palette. This
 * matters for integrated servers, where a biome instance may already contain the host's cosmetic preview.
 */
public final class BiomeColours {

    private static final Map<Biome, EnvironmentAttributeMap> ATTRIBUTES = Collections.synchronizedMap(
        new WeakHashMap<>());
    private static final Map<Biome, BiomeSpecialEffects> BASE = Collections.synchronizedMap(new WeakHashMap<>());

    public static BiomeSpecialEffects baseEffects(Biome biome) {

        return BASE.getOrDefault(biome, biome.getSpecialEffects());
    }

    public record NativeColours(BiomeSpecialEffects effects, EnvironmentAttributeMap attributes) {

    }

    public static NativeColours nativeColours(Biome biome) {

        return new NativeColours(baseEffects(biome), ATTRIBUTES.getOrDefault(biome, biome.getAttributes()));
    }

    public static void installNative(Biome biome, NativeColours nativeColours) {

        // Integrated-server registries can already contain the host's cosmetic preview.
        BASE.put(biome, nativeColours.effects());
        ATTRIBUTES.put(biome, nativeColours.attributes());
    }

    public static void apply(Biome biome, String id, BiomeColourSettings settings) {

        apply(biome, id, new ColourPalette(settings, ColourOverrides.empty(), ColourOverrides.empty()));
    }

    public static void apply(Biome biome, String id, ColourPalette settings) {

        BASE.putIfAbsent(biome, biome.getSpecialEffects());
        ATTRIBUTES.putIfAbsent(biome, biome.getAttributes());
        var colours = resolve(nativeColours(biome), id, settings);
        var access = (BiomeColoursAccessor) (Object) biome;
        access.rtg$effects(colours.effects());
        access.rtg$attributes(colours.attributes());
    }

    /**
     * Resolves colours without mutating a biome, including when preparing vanilla network data.
     */
    public static NativeColours resolve(NativeColours nativeColours, String id, ColourPalette settings) {

        var original = nativeColours.effects();
        var water = settings.resolve(id, WATER, original.waterColor()).argb();
        var grass = settings.resolve(id, GRASS, original.waterColor()).argb();
        var foliage = settings.resolve(id, FOLIAGE, original.waterColor()).argb();
        var dry = settings.resolve(id, DRY_FOLIAGE, original.waterColor()).argb();
        var effects = new BiomeSpecialEffects(water == null ? original.waterColor() : water,
            foliage == null ? original.foliageColorOverride() : Optional.of(foliage),
            dry == null ? original.dryFoliageColorOverride() : Optional.of(dry),
            grass == null ? original.grassColorOverride() : Optional.of(grass),
            grass == null ? original.grassColorModifier() : BiomeSpecialEffects.GrassColorModifier.NONE);
        var sky = settings.resolve(id, SKY, original.waterColor()).argb();
        var fog = settings.resolve(id, FOG, original.waterColor()).argb();
        var waterFog = settings.resolve(id, WATER_FOG, original.waterColor()).argb();
        var attributes = EnvironmentAttributeMap.builder().putAll(nativeColours.attributes());
        if (sky != null) {
            attributes.set(EnvironmentAttributes.SKY_COLOR, sky);
        }

        if (fog != null) {
            attributes.set(EnvironmentAttributes.FOG_COLOR, fog);
        }

        if (waterFog != null) {
            attributes.set(EnvironmentAttributes.WATER_FOG_COLOR, waterFog);
        }

        return new NativeColours(effects, attributes.build());
    }

    public static void restore(Biome biome) {

        var effects = BASE.remove(biome);
        var attributes = ATTRIBUTES.remove(biome);
        var access = (BiomeColoursAccessor) (Object) biome;
        if (effects != null) {
            access.rtg$effects(effects);
        }

        if (attributes != null) {
            access.rtg$attributes(attributes);
        }
    }

    private BiomeColours() {

    }
}
