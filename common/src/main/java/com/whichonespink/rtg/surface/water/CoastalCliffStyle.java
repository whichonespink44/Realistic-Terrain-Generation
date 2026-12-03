package com.whichonespink.rtg.surface.water;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.Rtg;

/**
 * Selects broad coastal rock families independently of biome and terrain noise.
 * Default layers share their vertical alignment across families. Badlands retain their own surfaces, while
 * snowy climates use the same layering with their own palette. Callers sample style and weathering once per column.
 */
public final class CoastalCliffStyle {

    public static final ResourceKey<NormalNoise.NoiseParameters> NOISE =
        ResourceKey.create(Registries.NOISE, Rtg.id("coastal_cliff_style"));

    public enum Family {

        PALE, DARK, WARM, FROZEN
    }

    private CoastalCliffStyle() {

    }

    public static boolean preservesBiome(Holder<Biome> biome) {

        return biome.is(BiomeTags.IS_BADLANDS);
    }

    public static Family family(double selection, boolean frozen) {

        if (frozen) {
            return Family.FROZEN;
        }

        if (selection >= .15) {
            return Family.PALE;
        }

        if (selection <= -.15) {
            return Family.DARK;
        }

        return Family.WARM;
    }

    public static Family family(double selection, boolean frozen, double patch) {

        return family(selection + Math.clamp(patch * 2, -1, 1) * .02, frozen);
    }

    public static boolean transition(double selection) {

        return Math.abs(Math.abs(selection) - .15) < .02;
    }

    /**
     * Caches four-block vertical anchors; absolute coordinates keep patches continuous between chunks.
     */
    public static final class PatchColumn {

        private int lastX, lastZ, lastCell;
        private boolean ready;
        private double lower, upper;

        public double sample(NormalNoise noise, int x, int y, int z) {

            int cell = Math.floorDiv(y, 4);
            if (!ready || x != lastX || z != lastZ || cell != lastCell) {
                if (ready && x == lastX && z == lastZ && cell == lastCell - 1) {
                    upper = lower;
                }
                else {
                    upper = noise.getValue(x * 4.0, (cell + 1) * 16.0, z * 4.0);
                }

                lower = noise.getValue(x * 4.0, cell * 16.0, z * 4.0);
                ready = true;
                lastX = x;
                lastZ = z;
                lastCell = cell;
            }

            double fraction = Math.floorMod(y, 4) / 4.0;
            double weight = fraction * fraction * (3 - 2 * fraction);
            return lower + (upper - lower) * weight;
        }
    }

    public static BlockState material(Family family, int y, int top, double weather) {

        return material(DefaultMaterials.BEDS, family, y, top, weather);
    }

    private static final class DefaultMaterials {

        private static final BlockState[][] BEDS = CoastalCliffPalettes.defaults().resolve();
    }

    public static BlockState material(BlockState[][] palettes, Family family, int y, int top, double weather) {

        var beds = palettes[family.ordinal()];
        int offset = (int) Math.round(weather * 2);
        return beds[Math.floorMod(y + offset, beds.length)];
    }
}
