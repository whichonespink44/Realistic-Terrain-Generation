package com.whichonespink.rtg.surface.rock;

import java.util.Objects;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.condition.LocalSlopeCondition;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Selects layered rock, slope-based rock mixtures and surface cover inside the native surface walk.
 * RockSurfaceRules supplies the surrounding biome, altitude and paint-depth conditions.
 *
 * <p>Each applied rule owns its heightmap, slope and column caches. Broader shelter queries use the terrain
 * sampler rather than neighbouring chunks. Seeded surface noise controls strata, weathering and cover without
 * consuming a decoration random sequence.
 *
 * <p>The resolved material palette is shared by applications of this rule and published after construction.
 * Missing block IDs fall back to the corresponding default material. Settings remain fixed for the rule's
 * lifetime, while mutable sampling state stays with its application.
 */
public final class RockSurfaceRule implements SurfaceRules.RuleSource {

    private final RockSurfaceSettings tuning;
    private volatile BlockState[] materials;

    public RockSurfaceRule(RockSurfaceSettings tuning) {

        this.tuning = tuning;
    }

    public RockSurfaceSettings tuning() {

        return tuning;
    }

    @Override
    public boolean equals(Object other) {

        return other instanceof RockSurfaceRule rule && Objects.equals(tuning, rule.tuning);
    }

    @Override
    public int hashCode() {

        return Objects.hashCode(tuning);
    }

    private BlockState[] materials() {

        BlockState[] result = materials;
        if (result != null) {
            return result;
        }

        // Block registration is complete by the first surface application.
        result = new BlockState[10];
        for (int i = 0; i < result.length; i++) {
            var id = Identifier.parse(tuning.material(i));
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                id = Identifier.parse(RockSurfaceSettings.DEFAULT_MATERIALS.get(i));
            }

            result[i] = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        }

        materials = result;
        return result;
    }

    private static final Gson JSON = new Gson();
    private static final Codec<RockSurfaceSettings> TUNING = Codec.PASSTHROUGH.xmap(
        d -> JSON.fromJson(d.convert(JsonOps.INSTANCE).getValue(), RockSurfaceSettings.class),
        t -> new Dynamic<>(JsonOps.INSTANCE, JSON.toJsonTree(t)));
    public static final MapCodec<RockSurfaceRule> CODEC = TUNING.fieldOf("tuning").xmap(RockSurfaceRule::new,
        RockSurfaceRule::tuning);

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("layered_rock"), CODEC);
    }

    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    /**
     * Smooth overlapping preferences, one slope calculation shared by every material.
     */
    public static int slopeMaterial(RockSurfaceSettings t, double angle, double variation, double selection,
                                    double background) {

        angle += Math.max(-1, Math.min(1, variation)) * t.slopeVariationDegrees();
        double cobble = .9 * preference(angle, t.brokenRockPreferredSlopeDegrees(), t.brokenRockSlopeSpreadDegrees());
        double tuff = 1.2 * preference(angle, t.middleMaterialPreferredSlopeDegrees(),
            t.middleMaterialSlopeSpreadDegrees());
        double cyan = .65 * preference(angle, t.steepMaterialPreferredSlopeDegrees(),
            t.steepMaterialSlopeSpreadDegrees());

        // Coherent noise chooses among smoothly varying weights. Background never disappears.
        double pick = Math.max(0, Math.min(.999999, .5 + selection * .65)) * (1 + cobble + tuff + cyan);
        if (pick < cobble) {
            return 3;
        }

        pick -= cobble;
        if (pick < tuff) {
            return 1;
        }

        pick -= tuff;
        if (pick < cyan) {
            return 0;
        }

        return t.backgroundMixAmount() > 0 && (t.backgroundMixAmount() >= 1 || background > .8 - 1.6 * t.backgroundMixAmount()) ? 4 : 5;
    }

    /**
     * Independent mask only replaces light background. Existing slope-selected rocks are untouched.
     */
    public static int backgroundMaterial(RockSurfaceSettings t, int original, double patch) {

        if ((original == 4 || original == 5) && t.backgroundPatchAmount() > 0 && (t.backgroundPatchAmount() >= 1 || patch > .8 - 1.6 * t.backgroundPatchAmount())) {
            return 1;
        }

        return original;
    }

    private static int hillsideMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                        double shelter, double edge) {

        double angle = Math.toDegrees(Math.atan(slope));
        double limit = tuning.coverMaximumSlopeDegrees();
        if (angle > limit) {
            return -1;
        }

        double fold = Math.clamp(shelter / 12, -2, 2) * tuning.coverShelterInfluence();
        double shelterScore = fold + .35 * edge - .5 * broadSlope;
        if (angle >= tuning.minimumSlopeDegrees() && shelterScore > tuning.shadowCutoff()) {
            return 9;
        }

        // Gentle shoulders can keep turf even where the wider hillside is steep.
        double turfScore = tuning.coverBias() + .35 * fold + .25 * edge - angle / limit - .28 * broadSlope;
        return turfScore > 0 ? 8 : -1;
    }

    static int slopeCoverMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                  double shelter, double edge, double weather) {

        double angle = Math.toDegrees(Math.atan(slope));
        double limit = tuning.coverMaximumSlopeDegrees();
        if (angle > limit + 6 * edge) {
            return -1;
        }

        if (tuning.woodlandFloor()) {

            // Signed curvature favours hollows. Gentler shelves can carry soil up a broader hillside.
            double fold = Math.clamp(shelter / 16, -1.5, 1.5) * tuning.coverShelterInfluence();
            double bench = Math.clamp(broadSlope - slope, -.6, .6);
            double soil = fold + .65 * bench - .20 * broadSlope + .38 * weather + .16 * edge;
            return soil > tuning.shadowCutoff() ? 9 : 8;
        }

        // In a fold, let the surrounding slope carry turf across a single steeper step.
        double fold = Math.clamp(shelter / 12, 0, 1) * tuning.coverShelterInfluence();
        double broadAngle = Math.toDegrees(Math.atan(broadSlope));
        // Steady terrace-scale changes without letting distant relief erase a local cliff.
        double coverAngle = angle + .25 * Math.clamp(broadAngle - angle, -12, 12);
        double effectiveAngle = coverAngle - .4 * Math.min(1, fold) * Math.max(0, coverAngle - broadAngle);
        double turfLimit = 40 * tuning.coverBias() + 10 * fold + 3 * edge - 6 * broadSlope;
        double margin = turfLimit - effectiveAngle;
        double edgeWidth = 6;
        if (Math.abs(margin) < edgeWidth) {

            // Reuse the wider weather field; fade its influence into the intact cover on either side.
            double edgeWeight = 1 - Math.abs(margin) / edgeWidth;
            margin += 3 * edgeWeight * Math.clamp(2 * weather, -1, 1);
        }

        // Let near-miss columns join the cover without changing the underlying placement fields.
        return margin >= -2 ? 8 : 9;
    }

    static int windsweptHillsMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                      double shelter, double edge, double weather) {

        return windsweptMixMaterial(tuning, slope, broadSlope, shelter, edge, weather, 0);
    }

    static int windsweptGravellyHillsMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                              double shelter, double edge, double weather) {

        return windsweptMixMaterial(tuning, slope, broadSlope, shelter, edge, weather, -.06);
    }

    private static int windsweptMixMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                            double shelter, double edge, double weather, double mixOffset) {

        double angle = Math.toDegrees(Math.atan(slope));
        double limit = tuning.coverMaximumSlopeDegrees();
        if (angle > limit + 6 * edge) {
            return -1;
        }

        // Grass is the foundation; coherent patches can cross both gentle and intermediate slopes.
        double broadAngle = Math.toDegrees(Math.atan(broadSlope));
        double coverAngle = angle + .25 * Math.clamp(broadAngle - angle, -12, 12);
        double gentle = Math.min(14, limit - 1);
        double exposure = Math.clamp((coverAngle - gentle) / (limit - gentle), 0, 1);
        exposure = exposure * exposure * (3 - 2 * exposure);
        double sheltered = Math.clamp(shelter / 12, -1, 1) * tuning.coverShelterInfluence();
        double threshold = .22 - .20 * exposure + .4 * (tuning.coverBias() - .3) + .04 * sheltered + mixOffset;
        double patch = Math.clamp(.8 * weather + .2 * edge, -1, 1);
        return patch > threshold ? 9 : 8;
    }

    static int windsweptForestMaterial(RockSurfaceSettings tuning, double slope, double broadSlope,
                                       double shelter, double edge, double weather) {

        double angle = Math.toDegrees(Math.atan(slope));
        double limit = tuning.coverMaximumSlopeDegrees();
        double exposure = Math.clamp((angle - (limit - 14)) / 12, 0, 1);
        exposure = exposure * exposure * (3 - 2 * exposure);
        // The existing broad cover field varies the transition only on steep banks.
        double boundary = .5 + .35 * Math.clamp(edge, -1, 1);
        if (exposure > boundary) {
            return -1;
        }

        return slopeCoverMaterial(tuning, slope, broadSlope, shelter, edge, weather);
    }

    private static double preference(double angle, double centre, double spread) {

        double v = Math.max(0, 1 - Math.abs(angle - centre) / spread);
        return v * v * (3 - 2 * v);
    }

    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        var palette = materials();
        var regional = tuning.regionalEnabled() ? tuning.regional().resolve(palette) : null;
        var styles = regional == null ? null : access.rtg$random().getOrCreateNoise(CoastalCliffStyle.NOISE);
        return new SurfaceRules.SurfaceRule() {
            private int[] heights;
            private double[] slopes, shelter, broadSlopes;
            private int coverSlot = -1;
            private int lastX, lastZ;
            private boolean ready, green, snow, climateSnow;
            private double warp, weather, broken, slope;
            private int rockSlot;
            private double regionalSelection;
            private boolean regionalTransition;
            private RegionalRockPalettes.Family regionalFamily;
            private CoastalCliffStyle.PatchColumn regionalPatches;

            private BlockState rock(int x, int y, int z) {

                if (regional == null) {
                    return palette[rockSlot];
                }

                var family = regionalFamily;
                if (regionalTransition) {
                    if (regionalPatches == null) {
                        regionalPatches = new CoastalCliffStyle.PatchColumn();
                    }

                    family = RegionalRockPalettes.family(regionalSelection, regionalPatches.sample(noise, x, y, z));
                }

                return regional[family.ordinal()][rockSlot];
            }

            private double height(int x, int z) {

                return TerrainQueryCache.height(access.rtg$random().sampler(), x, z);
            }

            private void prepare() {

                heights = new int[256];
                slopes = new double[256];
                var chunk = access.rtg$chunk();
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        heights[z * 16 + x] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                    }
                }

                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        slopes[z * 16 + x] = LocalSlopeCondition.slope(heights, x, z);
                    }
                }

                shelter = new double[4];
                broadSlopes = new double[4];
                if (tuning.greenHollowAmount() <= 0 && tuning.treatmentValue() < 2.5) {
                    return;
                }

                int bx = access.rtg$x() & ~15, bz = access.rtg$z() & ~15;

                // Twenty bounded nominal samples per active chunk/rule, interpolated between shared corners.
                for (int iz = 0; iz < 2; iz++) {
                    for (int ix = 0; ix < 2; ix++) {
                        int x = bx + ix * 16, z = bz + iz * 16;
                        double h = height(x, z);
                        double[] rises = {height(x - 64, z) - h, height(x + 64, z) - h, height(x, z - 64) - h, height(x,
                            z + 64) - h};
                        if (tuning.treatmentValue() >= 2.5) {

                            // Shared world-grid corners keep the broad field continuous across chunk edges.
                            // Signed curvature distinguishes a hollow from a crest. Opposed rises find gullies.
                            shelter[iz * 2 + ix] = (rises[0] + rises[1] + rises[2] + rises[3]) * .25;
                            broadSlopes[iz * 2 + ix] = Math.hypot((rises[1] - rises[0]) / 128,
                                (rises[3] - rises[2]) / 128);
                            continue;
                        }

                        java.util.Arrays.sort(rises);

                        // Three directions must rise: avoids greening flat summits and open valley sides.
                        shelter[iz * 2 + ix] = rises[1];
                    }
                }
            }

            public BlockState tryApply(int x, int y, int z) {

                if (heights == null) {
                    prepare();
                }

                int index = (z & 15) * 16 + (x & 15), top = heights[index];
                if (!ready || lastX != x || lastZ != z) {
                    ready = true;
                    lastX = x;
                    lastZ = z;
                    slope = slopes[index];
                    if (styles != null) {
                        regionalSelection = styles.getValue(x, 0, z);
                        regionalFamily = RegionalRockPalettes.family(regionalSelection, 0);
                        regionalTransition = RegionalRockPalettes.transition(regionalSelection);
                    }

                    // Two seeded wavelengths bend the tilted strata without periodic sine waves.
                    if (tuning.treatmentValue() < 1.5) {
                        warp = (noise.getValue(x * .12, 0, z * .12) * 1.8 + noise.getValue(x * .45, 71,
                            z * .45) * .55) * tuning.layerUndulation() + x * .28 - z * .18;
                    }

                    weather = noise.getValue(x * 1.7, 47, z * 1.7);
                    climateSnow = false;
                    if (tuning.snowCoverEnabled() && tuning.snowCover().eligible(top, slope)) {
                        // Match the geographical climate plane; sample once per eligible surface column.
                        double temperature = access.rtg$random().sampler().temperature().compute(
                            new DensityFunction.SinglePointContext(x, 128, z));
                        climateSnow = tuning.snowCover().covers(top, slope, temperature, weather);
                    }

                    if (tuning.treatmentValue() < 1.5) {
                        broken = noise.getValue(x * 4.1, 103, z * 4.1);
                    }

                    double u = (x & 15) / 16.0, v = (z & 15) / 16.0;
                    double s = (shelter[0] * (1 - u) + shelter[1] * u) * (1 - v) + (shelter[2] * (1 - u) + shelter[3] * u) * v;
                    green = tuning.treatmentValue() < 2.5 && tuning.greenHollowAmount() > 0 && slope < .35 && s > 5 && weather > .6 - 1.2 * tuning.greenHollowAmount();
                    if (tuning.treatmentValue() >= 2.5) {
                        double broad = (broadSlopes[0] * (1 - u) + broadSlopes[1] * u) * (1 - v) + (broadSlopes[2] * (1 - u) + broadSlopes[3] * u) * v;
                        double edge = noise.getValue(x / tuning.coverPatchScale(), 719, z / tuning.coverPatchScale());
                        if (tuning.screeCover() && access.rtg$biome().is(Biomes.WINDSWEPT_HILLS)) {
                            coverSlot = windsweptHillsMaterial(tuning, slope, broad, s, edge, weather);
                        }
                        else if (tuning.screeCover() && access.rtg$biome().is(Biomes.WINDSWEPT_GRAVELLY_HILLS)) {
                            coverSlot = windsweptGravellyHillsMaterial(tuning, slope, broad, s, edge, weather);
                        }
                        else if (tuning.woodlandFloor() && access.rtg$biome().is(Biomes.WINDSWEPT_FOREST)) {
                            coverSlot = windsweptForestMaterial(tuning, slope, broad, s, edge, weather);
                        }
                        else if (tuning.screeCover() || tuning.woodlandFloor()) {
                            coverSlot = slopeCoverMaterial(tuning, slope, broad, s, edge, weather);
                        }
                        else if (tuning.hillsideCover()) {
                            coverSlot = hillsideMaterial(tuning, slope, broad, s, edge);
                        }
                        else {
                            snow = slope <= Math.tan(Math.toRadians(tuning.coverMaximumSlopeDegrees()))
                                && tuning.coverBias() + Math.clamp(s / 12, -2,
                                2) * tuning.coverShelterInfluence() - 1.2 * broad + .35 * edge > 0;
                        }
                    }

                    if (tuning.treatmentValue() >= 1.5) {
                        double scale = tuning.rockPatchScale();
                        double blend = noise.getValue(x / scale, 193, z / scale);
                        double background = noise.getValue(x / (scale * 1.8), 311, z / (scale * 1.8));
                        rockSlot = slopeMaterial(tuning, Math.toDegrees(Math.atan(slope)), weather, blend, background);
                        if (tuning.backgroundPatchAmount() > 0 && (rockSlot == 4 || rockSlot == 5)) {
                            double patchScale = tuning.backgroundPatchScale();
                            rockSlot = backgroundMaterial(tuning, rockSlot,
                                noise.getValue(x / patchScale, 557, z / patchScale));
                        }
                    }
                }

                if (climateSnow && y <= top && y > top - tuning.snowCover().depth()) {
                    return Blocks.SNOW_BLOCK.defaultBlockState();
                }

                if (y == top && coverSlot >= 0) {
                    return palette[coverSlot];
                }

                if (snow && y >= top - 3) {
                    return palette[y == top ? 8 : 9];
                }

                if (green && y >= top - 3) {
                    return palette[y == top ? 8 : 9];
                }

                if (tuning.treatmentValue() >= 1.5) {
                    return rock(x, y, z);
                }

                double layer = (y + warp) / tuning.layerSpacing();
                long band = (long) Math.floor(layer);
                double phase = layer - band;

                // Each layer has its own thickness and seam position. No additional density queries.
                long hash = band * 0x9E3779B97F4A7C15L;
                hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
                hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
                hash ^= hash >>> 31;
                double variation = (hash >>> 11) * 0x1.0p-53;
                if (tuning.paleSeamWidth() > 0 && phase < tuning.paleSeamWidth() && weather > .18) {
                    return palette[6];
                }

                double seam = Math.abs(phase - (.35 + .18 * variation + .035 * weather));
                if (seam < .018 * tuning.seamWeathering() && weather > .35 && slope > .6) {
                    return palette[7];
                }

                if (seam < (.15 + .12 * variation) * tuning.seamWeathering() * (1 + weather * .35)) {
                    return palette[broken > .12 && slope > .5 ? 0 : 1];
                }

                if (slope < .65 && broken > .28) {
                    return palette[3];
                }

                if (Math.abs(phase - (.79 + .035 * weather)) < .08 + .055 * (1 - variation)) {
                    return palette[4];
                }

                if (broken > .45 && weather > 0) {
                    return palette[1];
                }

                return palette[5];
            }
        };
    }
}
