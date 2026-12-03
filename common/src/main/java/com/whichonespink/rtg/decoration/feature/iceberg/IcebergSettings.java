package com.whichonespink.rtg.decoration.feature.iceberg;

import com.google.gson.annotations.SerializedName;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Stores iceberg dimensions, regional spacing, shape variation and shading materials.
 * The feature codec uses the recipe JSON representation, including aliases for the older snow
 * material and coverage fields.
 *
 * <p>Construction validates ranges and material identifier syntax. Missing optional values receive
 * defaults. Both depth fields are forced to five, matching Icebergs' fixed underside rather than
 * providing independently adjustable depth.
 *
 * <p>Editing methods return new settings and keep paired height and width bounds ordered. Material
 * availability and suitability are checked by Icebergs when placing the feature.
 */
public record IcebergSettings(int minHeight, int maxHeight, int minWidth, int maxWidth, int minDepth, int maxDepth,
                              int spacing, double splitChance, double roughness,
                              @SerializedName(value = "detailCoverage", alternate = {"snowCoverage"}) double detailCoverage,
                              String body, String accent,
                              @SerializedName(value = "detail", alternate = {"snow"}) String detail, Double shading,
                              Double siteChance, Integer minOceanDepth) implements FeatureConfiguration {

    public static final Codec<IcebergSettings> CODEC = Codec.PASSTHROUGH.xmap(d -> RecipeBook.GSON.fromJson(d.convert(JsonOps.INSTANCE).getValue(), IcebergSettings.class), settings -> new Dynamic<>(JsonOps.INSTANCE, RecipeBook.GSON.toJsonTree(settings)));

    public IcebergSettings {

        minDepth = 5;
        maxDepth = 5;
        minOceanDepth = minOceanDepth == null ? 12 : minOceanDepth;
        if (minOceanDepth < 6 || minOceanDepth > 48) {
            throw new IllegalArgumentException("Invalid minimum ocean depth");
        }

        shading = shading == null ? .45 : shading;
        siteChance = siteChance == null ? .65 : siteChance;
        if (minHeight < 4 || maxHeight > 96 || minHeight > maxHeight || minWidth < 12 || maxWidth > 192 || minWidth > maxWidth || minDepth < 4 || maxDepth > 96 || minDepth > maxDepth || spacing < 0 || spacing > 128) {
            throw new IllegalArgumentException("Invalid iceberg dimensions");
        }

        for (double v : new double[]{splitChance, roughness, detailCoverage, shading, siteChance}) {
            if (!Double.isFinite(v) || v < 0 || v > 1) {
                throw new IllegalArgumentException("Invalid iceberg coverage");
            }
        }

        for (String id : new String[]{body, accent, detail}) {
            net.minecraft.resources.Identifier.parse(id);
        }
    }

    public static IcebergSettings defaults() {

        return new IcebergSettings(32, 72, 72, 144, 5, 5, 48, .4, .45, .035, "minecraft:packed_ice", "minecraft:blue_ice", "minecraft:ice", .45, .65, 12);
    }

    public IcebergSettings minHeight(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(rounded, Math.max(rounded, maxHeight), minWidth, maxWidth, minDepth, maxDepth,
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings maxHeight(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(Math.min(minHeight, rounded), rounded, minWidth, maxWidth, minDepth, maxDepth,
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings minWidth(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, rounded, Math.max(rounded, maxWidth), minDepth, maxDepth,
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings maxWidth(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, Math.min(minWidth, rounded), rounded, minDepth, maxDepth,
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings minDepth(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, rounded, Math.max(rounded, maxDepth),
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings maxDepth(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, Math.min(minDepth, rounded), rounded,
            spacing, splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings spacing(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, rounded,
            splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings splitChance(double value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing, value,
            roughness, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings roughness(double value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, value, detailCoverage, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings detailCoverage(double value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, value, body, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings shading(double value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, body, accent, detail, value, siteChance, minOceanDepth);
    }

    public IcebergSettings siteChance(double value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, body, accent, detail, shading, value, minOceanDepth);
    }

    public IcebergSettings minOceanDepth(double value) {

        int rounded = (int) Math.round(value);
        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, body, accent, detail, shading, siteChance, rounded);
    }

    public IcebergSettings body(String value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, value, accent, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings accent(String value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, body, value, detail, shading, siteChance, minOceanDepth);
    }

    public IcebergSettings detail(String value) {

        return new IcebergSettings(minHeight, maxHeight, minWidth, maxWidth, minDepth, maxDepth, spacing,
            splitChance, roughness, detailCoverage, body, accent, value, shading, siteChance, minOceanDepth);
    }

    public static Brush brush() {

        return new Brush(java.util.UUID.randomUUID().toString(), "Icebergs", "rtg:icebergs", true, new BrushDistribution(1, 256, .15), RecipeBook.GSON.toJsonTree(defaults()).getAsJsonObject());
    }
}
