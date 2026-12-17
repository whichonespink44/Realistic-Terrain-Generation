package com.whichonespink.rtg.surface;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Independent surface cover and underlying beds for one biome.
 */
public record BiomeSurfaceSettings(Cover cover, Strata strata, TerrestrialSurface treatment) {

    private static final TerrestrialSurface INHERITED = new TerrestrialSurface(
        TerrestrialSurface.Mode.INHERIT, null, null, false);

    public BiomeSurfaceSettings(Cover cover, Strata strata) {

        this(cover, strata, null);
    }

    public boolean usesSurfaceRule() {

        return treatment.mode() == TerrestrialSurface.Mode.REPLACE
            || treatment.mode() == TerrestrialSurface.Mode.EXTEND && treatment.rock().enabled();
    }

    public boolean compilesGroundMixes() {

        return treatment.mode() == TerrestrialSurface.Mode.REPLACE;
    }

    public BiomeSurfaceSettings treatment(TerrestrialSurface value) {

        return new BiomeSurfaceSettings(cover, strata, value);
    }

    public static final Codec<BiomeSurfaceSettings> CODEC = Codec.PASSTHROUGH.xmap(
        BiomeSurfaceSettings::decode, BiomeSurfaceSettings::encode);

    public BiomeSurfaceSettings {

        cover = cover == null ? Cover.defaults() : cover;
        strata = strata == null ? Strata.defaults() : strata;
        treatment = treatment == null ? INHERITED : treatment;
    }

    private static BiomeSurfaceSettings decode(Dynamic<?> value) {

        return RecipeBook.GSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), BiomeSurfaceSettings.class);
    }

    private static Dynamic<?> encode(BiomeSurfaceSettings value) {

        return new Dynamic<>(JsonOps.INSTANCE, RecipeBook.GSON.toJsonTree(value));
    }

    public static BiomeSurfaceSettings defaults() {

        return new BiomeSurfaceSettings(null, null);
    }

    public BiomeSurfaceSettings cover(Cover value) {

        return new BiomeSurfaceSettings(value, strata, treatment);
    }

    public BiomeSurfaceSettings strata(Strata value) {

        return new BiomeSurfaceSettings(cover, value, treatment);
    }

    public record Heights(boolean relativeToSea, int minimum, int maximum) {

        public Heights {

            if (minimum < -4096 || maximum > 4096 || minimum > maximum) {
                throw new IllegalArgumentException("Invalid surface height range");
            }
        }

        public static Heights defaults() {

            return new Heights(true, 0, 4096);
        }

        public boolean contains(int y, int sea) {

            int height = relativeToSea ? y - sea : y;
            return height >= minimum && height <= maximum;
        }
    }

    public record Cover(boolean enabled, double threshold, double variation, Heights heights, Boolean degrees) {

        public Cover(boolean enabled, double threshold, double variation, Heights heights) {

            this(enabled, threshold, variation, heights, null);
        }

        public Cover angular() {

            if (Boolean.TRUE.equals(degrees)) {
                return this;
            }

            double span = Math.atan(threshold + variation) - Math.atan(threshold - variation);
            return new Cover(enabled, Math.toDegrees(Math.atan(threshold)), Math.toDegrees(span) / 2, heights, true);
        }

        public Cover {

            range(threshold, 0, Boolean.TRUE.equals(degrees) ? 90 : 3, "slope threshold");
            range(variation, 0, Boolean.TRUE.equals(degrees) ? 90 : 1, "slope variation");
            heights = heights == null ? Heights.defaults() : heights;
        }

        public static Cover defaults() {

            return new Cover(false, .5, .12, Heights.defaults());
        }

        public boolean exposed(double slope, double noise, int y, int sea) {

            double limit = threshold + variation * noise;
            if (Boolean.TRUE.equals(degrees)) {
                limit = Math.tan(Math.toRadians(Math.clamp(limit, 0, 90)));
            }

            return enabled && heights.contains(y, sea) && slope >= limit;
        }
    }

    public record Layer(String block, int thickness) {

        public Layer {

            if (block == null || block.isBlank() || thickness < 1 || thickness > 32) {
                throw new IllegalArgumentException("Strata layer requires a block and thickness from 1 to 32");
            }

            Identifier.parse(block);
        }
    }

    private static List<Layer> defaultLayers() {

        String[] materials = {"terracotta", "orange_terracotta", "red_terracotta", "white_terracotta",
            "light_gray_terracotta", "terracotta", "orange_terracotta", "yellow_terracotta", "brown_terracotta",
            "terracotta", "red_terracotta", "orange_terracotta", "light_gray_terracotta", "white_terracotta",
            "orange_terracotta", "terracotta", "brown_terracotta"};
        int[] widths = {7, 5, 3, 2, 1, 6, 4, 2, 2, 8, 2, 5, 1, 2, 6, 4, 2};
        var result = new ArrayList<Layer>();
        for (int index = 0; index < widths.length; index++) {
            result.add(new Layer("minecraft:" + materials[index], widths[index]));
        }

        return List.copyOf(result);
    }

    public record Strata(boolean enabled, List<Layer> layers, double strength, double scale,
                         Heights heights) {

        public Strata {

            layers = layers == null ? defaultLayers() : List.copyOf(layers);
            if (layers.isEmpty() || layers.size() > 64) {
                throw new IllegalArgumentException("Strata require between 1 and 64 layers");
            }

            range(strength, 0, 32, "strata variation");
            range(scale, .1, 256, "strata scale");
            heights = heights == null ? Heights.defaults() : heights;
        }

        public static Strata defaults() {

            return new Strata(false, null, 3, 1 / .22, Heights.defaults());
        }

        public BlockState[] beds() {

            var beds = new ArrayList<BlockState>();
            for (var layer : layers) {
                var state = SurfaceMaterial.resolve(layer.block());
                for (int i = 0; i < layer.thickness(); i++) {
                    beds.add(state);
                }
            }

            return beds.toArray(new BlockState[0]);
        }
    }

    private static void range(double value, double minimum, double maximum, String label) {

        if (!Double.isFinite(value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException("Invalid " + label);
        }
    }
}
