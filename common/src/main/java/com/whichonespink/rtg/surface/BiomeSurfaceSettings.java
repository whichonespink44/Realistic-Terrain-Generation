package com.whichonespink.rtg.surface;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.rule.BadlandsStrata;

/**
 * Independent surface cover and underlying beds for one biome.
 */
public record BiomeSurfaceSettings(Cover cover, Strata strata) {

    public static final Codec<BiomeSurfaceSettings> CODEC = Codec.PASSTHROUGH.xmap(
        BiomeSurfaceSettings::decode, BiomeSurfaceSettings::encode);

    public BiomeSurfaceSettings {

        cover = cover == null ? Cover.defaults() : cover;
        strata = strata == null ? Strata.defaults() : strata;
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

        return new BiomeSurfaceSettings(value, strata);
    }

    public BiomeSurfaceSettings strata(Strata value) {

        return new BiomeSurfaceSettings(cover, value);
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

    public record Cover(boolean enabled, double threshold, double variation, Heights heights) {

        public Cover {

            range(threshold, 0, 3, "slope threshold");
            range(variation, 0, 1, "slope variation");
            heights = heights == null ? Heights.defaults() : heights;
        }

        public static Cover defaults() {

            return new Cover(false, .5, .12, Heights.defaults());
        }

        public boolean exposed(double slope, double noise, int y, int sea) {

            return enabled && heights.contains(y, sea) && slope >= threshold + variation * noise;
        }
    }

    public record Strata(boolean enabled, List<BadlandsStrata.Layer> layers, double strength, double scale,
                         Heights heights) {

        public Strata {

            layers = layers == null ? BadlandsStrata.defaults().layers() : List.copyOf(layers);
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

        public BadlandsStrata.Resolved resolve() {

            return new BadlandsStrata(layers, "minecraft:stone", "minecraft:stone").resolve();
        }
    }

    private static void range(double value, double minimum, double maximum, String label) {

        if (!Double.isFinite(value) || value < minimum || value > maximum) {
            throw new IllegalArgumentException("Invalid " + label);
        }
    }
}
