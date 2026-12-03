package com.whichonespink.rtg.workbench.map;

import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

import static com.whichonespink.rtg.terrain.ProfileSignals.smooth;

/**
 * Produces estimated heights, terrain families and display shading for the scouting map.
 *
 * <p>Biome assignments come from TerrainSampler. Heights use the density graph's depth signal,
 * while terrain families approximate the dominant blend contribution from geographic masks.
 * Neither is a survey of final blocks or chunk heightmaps.</p>
 */
public final class MapTerrain {

    public enum Family {

        UPLANDS("Rolling uplands", 0xFF78A46B), LOWLANDS("Gentle lowlands", 0xFFB8D082), RUGGED("Rugged hills",
            0xFF8B815C),
        PLATEAUS("Plateaus / mesas", 0xFFBD7652), ARID("Arid lowlands", 0xFFE6CD85), MOUNTAINS("Mountain ranges",
            0xFFCECAD6),
        WETLANDS("Wetlands", 0xFF477D70), RIVERS("River channels", 0xFF489FD4), LAKES("Lake basins", 0xFF4AC3C9),
        SHELVES("Ocean shelves", 0xFF31639D), OCEANS("Ocean basins", 0xFF1A315D), ISLANDS("Offshore islands",
            0xFFC797B9), COASTS("Coastal transition", 0xFFE5DFB0);
        public final String label;
        public final int colour;

        Family(String label, int colour) {

            this.label = label;
            this.colour = colour;
        }
    }

    private static void blend(double[] weights, Family family, double amount) {

        for (int i = 0; i < weights.length; i++) {
            weights[i] *= 1 - amount;
        }

        weights[family.ordinal()] += amount;
    }

    public static BiomeMapData.Sample sample(TerrainSampler sampler, GenerationSettings tuning, int x, int z) {

        return sample(sampler, tuning, x, z, MapSlice.SURFACE);
    }

    public static BiomeMapData.Sample sample(TerrainSampler sampler, GenerationSettings tuning, int x, int z,
                                             MapSlice slice) {

        String biome = sampler.biome(x, slice.y(), z);

        // Match the quart-grid column used by the biome selector, reusing its horizontal cache.
        int bx = Math.floorDiv(x, 4) * 4, bz = Math.floorDiv(z, 4) * 4;
        var climate = sampler.random().sampler();
        float height = (float) (128 + 128 * climate.depth().compute(
            new DensityFunction.SinglePointContext(bx, 128, bz)));
        var s = TerrainSignals.sample(climate, bx, bz);
        double[] weights = new double[Family.values().length];
        weights[Family.UPLANDS.ordinal()] = 1;
        double steep = .65 * smooth(.50, .80, Math.abs(s.w()));
        blend(weights, Family.LOWLANDS, lerp(smooth(-.22, .40, s.e()), TerrainMasks.mask("lowlands", s), steep));
        blend(weights, Family.RUGGED, TerrainMasks.mask("rugged", s));
        blend(weights, Family.PLATEAUS, TerrainMasks.mask("plateaus", s));
        blend(weights, Family.ARID, TerrainMasks.mask("arid", s));
        blend(weights, Family.MOUNTAINS,
            lerp(1 - smooth(-.65, -.12, s.e()), TerrainMasks.mask("mountains", s), steep));
        if (tuning.simplex().aridRegions()) {
            double arid = TerrainMasks.aridProvince(s), mesa = TerrainMasks.aridMesa(s);
            for (int i = 0; i < weights.length; i++) {
                weights[i] *= 1 - arid;
            }

            weights[Family.PLATEAUS.ordinal()] += arid * mesa;
            weights[Family.ARID.ordinal()] += arid * (1 - mesa);
        }

        blend(weights, Family.WETLANDS, TerrainMasks.mask("wetlands", s));
        blend(weights, Family.RIVERS, TerrainMasks.mask("rivers", s));
        blend(weights, Family.LAKES, TerrainMasks.lakeStrength(s));
        double land = smooth(tuning.coast().oceanAt(), tuning.coast().landAt(), s.c());
        for (int i = 0; i < weights.length; i++) {
            weights[i] *= land;
        }

        double shelf = smooth(-.7, tuning.coast().oceanAt(), s.c());
        weights[Family.SHELVES.ordinal()] += (1 - land) * shelf;
        weights[Family.OCEANS.ordinal()] += (1 - land) * (1 - shelf);
        blend(weights, Family.ISLANDS, TerrainMasks.mask("islands", s));
        int best = 0;
        for (int i = 1; i < weights.length; i++) {
            if (weights[i] > weights[best]) {
                best = i;
            }
        }

        var family = Family.values()[best];
        if (land > .15 && land < .85 && family != Family.ISLANDS) {
            family = Family.COASTS;
        }

        return new BiomeMapData.Sample(biome, height, family);
    }

    private static double lerp(double a, double b, double t) {

        return a + (b - a) * t;
    }

    public enum View {

        BIOMES("Biomes"), ELEVATION("Elevation"), TERRAIN("Terrain families");
        public final String label;

        View(String label) {

            this.label = label;
        }
    }

    private static final double[] LEVELS = {-64, 0, 40, 62.99, 63, 85, 120, 160, 220, 320};
    private static final int[] COLOURS = {0xFF0B1838, 0xFF17345D, 0xFF246994, 0xFF65BDD0, 0xFF638A52, 0xFF90AA68, 0xFFC6BB7A, 0xFFB68B65, 0xFF918A94, 0xFFF0EEF4};

    public static int elevation(double y) {

        if (y <= LEVELS[0]) {
            return COLOURS[0];
        }

        for (int i = 1; i < LEVELS.length; i++) {
            if (y <= LEVELS[i]) {
                return mix(COLOURS[i - 1], COLOURS[i], (y - LEVELS[i - 1]) / (LEVELS[i] - LEVELS[i - 1]));
            }
        }

        return COLOURS[COLOURS.length - 1];
    }

    private static int mix(int a, int b, double t) {

        int c = 0xFF000000;
        for (int shift : new int[]{0, 8, 16}) {
            c |= ((int) Math.round(lerp((a >>> shift) & 255, (b >>> shift) & 255, t))) << shift;
        }

        return c;
    }

    public static int shade(int c, double shade) {

        int out = 0xFF000000;
        for (int shift : new int[]{0, 8, 16}) {
            out |= (int) Math.clamp(((c >>> shift) & 255) * shade, 0, 255) << shift;
        }

        return out;
    }

    public static int colour(BiomeMapData map, int x, int z, View view) {

        if (map.biome(x, z).equals("rtg:unmapped")) {
            return 0xFF161C19;
        }

        if (view == View.ELEVATION) {
            return elevation(map.height(x, z));
        }

        if (view == View.TERRAIN) {
            return map.family(x, z).colour;
        }

        int colour = BiomeMapData.colour(map.biome(x, z));
        int x0 = Math.max(0, x - 1), x1 = Math.min(map.size() - 1, x + 1), z0 = Math.max(0, z - 1), z1 = Math.min(
            map.size() - 1, z + 1);
        double spacing = map.span() / (double) map.size();
        double dx = (map.height(x1, z) - map.height(x0, z)) / (Math.max(1, x1 - x0) * spacing), dz = (map.height(x,
            z1) - map.height(x, z0)) / (Math.max(1, z1 - z0) * spacing);
        double light = (.8 + .45 * dx + .45 * dz) / Math.sqrt(1 + dx * dx + dz * dz);
        return shade(colour, Math.clamp(.55 + .6 * light, .45, 1.15));
    }
}
