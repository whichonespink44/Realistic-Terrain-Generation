package com.whichonespink.rtg.surface;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.SurfaceBook.Rule;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Snow;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;
import com.whichonespink.rtg.surface.rock.RockRegionSelector;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;

/**
 * One native surface walk. Ground selection is column-wide, rock eligibility is per block.
 */
public final class TerrestrialColumn {

    private final Map<String, BlockState> materials = new HashMap<>();
    private final LevelReader region = SurfaceMaterial.REGION.get();
    private final SurfaceContextAccessor access;
    private final SurfaceTerrain terrain;
    private final NormalNoise noise;
    private final SurfaceColumns columns;
    private SurfaceTerrain rockTerrain;
    private final long seed;
    private final int sea;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int x, z, top, fillerDepth, snowDepth, offset;
    private BlockState surface, filler, rock;
    private int evaluated, accepted;
    private String[] rockMaterials;
    private boolean dry;
    private NormalNoise styles;
    private CoastalCliffStyle.PatchColumn patches;
    private double selection;
    private boolean transition, dark;
    private boolean solidSnowBase;

    public TerrestrialColumn(SurfaceContextAccessor access, int sea) {

        this.access = access;
        this.sea = sea;
        var random = access.rtg$random();
        seed = ((SurfaceSeed) (Object) random).rtg$surfaceSeed();
        noise = random.getOrCreateNoise(Noises.SURFACE);
        terrain = new SurfaceTerrain(access.rtg$chunk(), Heightmap.Types.OCEAN_FLOOR_WG, random.sampler());
        columns = new SurfaceColumns(terrain.local(), noise);
    }

    static boolean safe(BlockState state) {

        return state != null && state.isSolidRender() && unprotected(state);
    }

    private static boolean unprotected(BlockState state) {

        return state.getFluidState().isEmpty()
            && !state.hasBlockEntity() && !state.is(Blocks.BEDROCK) && !state.is(BlockTags.FEATURES_CANNOT_REPLACE);
    }

    private BlockState resolve(String id) {

        if (id.isEmpty()) {
            return null;
        }

        return materials.computeIfAbsent(id, SurfaceMaterial::resolve);
    }

    private BlockState material(String id, int y) {

        var state = resolve(id);
        return supported(state, y) ? state : null;
    }

    private BlockState at(int y) {

        return access.rtg$chunk().getBlockState(pos.set(x, y, z));
    }

    public void begin(int bx, int bz, int y, BiomeSurfaceSettings features, SurfaceBook.Base base,
                      List<Rule> mixes, BlockState normal) {

        x = bx;
        z = bz;
        top = terrain.local().top(x, z);
        solidSnowBase = features.treatment().mode() == Mode.REPLACE && base.top().equals("minecraft:snow_block");
        dry = y == top && at(top + 1).isAir();
        if (!dry) {
            return;
        }

        var treatment = features.treatment();
        evaluated = 0;
        accepted = 0;
        rock = null;
        if (treatment.rock().enabled() && treatment.rock().dark() != null) {
            if (styles == null) {
                styles = access.rtg$random().getOrCreateNoise(CoastalCliffStyle.NOISE);
            }

            selection = styles.getValue(x, 0, z);
            transition = RockRegionSelector.transition(selection);
            dark = RockRegionSelector.family(selection, 0) == RockRegionSelector.Family.DARK;
        }

        if (treatment.mode() == Mode.EXTEND) {
            return;
        }

        var strata = features.strata();
        offset = 0;
        if (strata.enabled() && strata.strength() != 0) {
            offset = (int) Math.round(strata.strength() * noise.getValue(x / strata.scale(), 0, z / strata.scale()));
        }

        snowDepth = snow(treatment.snow());
        surface = null;
        filler = null;
        fillerDepth = -1;
        if (columns.exposed(features.cover(), x, z, sea)) {
            return;
        }

        surface = material(base.top(), top);
        if (surface == null) {
            surface = normal == null ? at(top) : normal;
        }

        boolean matched = false;
        String block = base.filler();
        fillerDepth = base.depth();
        String groundId = null;
        for (Rule rule : mixes) {
            if (!rule.enabled()) {
                continue;
            }

            if (rule.target() == Target.SELECTED) {
                if (groundId == null) {
                    groundId = BuiltInRegistries.BLOCK.getKey(surface.getBlock()).toString();
                }

                if (!rule.ground().contains(groundId)) {
                    continue;
                }
            }

            if (!SurfaceRuntime.accepts(rule, terrain, seed, x, z, sea)) {
                continue;
            }

            var replacement = material(rule.material(seed, x, z), top);
            if (replacement == null) {
                continue;
            }

            var options = rule.options();
            surface = replacement;
            matched = true;
            if (options != null) {
                if (!options.filler().isEmpty()) {
                    block = options.filler();
                }

                if (options.depth() >= 0) {
                    fillerDepth = options.depth();
                }
            }

            break;
        }

        if (!matched && base.requiresMix()) {
            // Leave both the top and its filler to rock shading or strata.
            fillerDepth = -1;
            return;
        }

        if (fillerDepth < 0) {
            fillerDepth = Math.max(0, access.rtg$surfaceDepth());
        }

        filler = resolve(block);
    }

    static boolean matches(Rule rule, BlockState state) {

        return rule.target() != Target.SELECTED
            || rule.ground().contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
    }

    public BlockState paint(int y, BiomeSurfaceSettings features, BlockState[] beds, BlockState normal) {

        // Native rules can also propose powder on a lower ledge outside the outdoor paint pass.
        if (solidSnowBase && normal != null && normal.is(Blocks.POWDER_SNOW)) {
            normal = Blocks.SNOW_BLOCK.defaultBlockState();
        }

        int depth = top - y;
        if (!dry || depth < 0 || access.rtg$stoneDepthAbove() != depth + 1) {
            return normal;
        }

        var treatment = features.treatment();
        var shading = treatment.rock();
        boolean extend = treatment.mode() == Mode.EXTEND;

        // The native proposal can be translucent, like ice. The actual substrate still has to pass safe().
        if (normal != null && !safe(normal)) {
            if (extend || !unprotected(normal)
                || !normal.isCollisionShapeFullBlock(access.rtg$chunk(), pos.set(x, y, z))) {
                return normal;
            }
        }

        var strata = features.strata();
        boolean band = !extend && beds != null && strata.heights().contains(y, sea);
        if (!band && depth >= shading.depth() && depth >= snowDepth && depth > Math.max(16, fillerDepth)) {
            return normal;
        }

        if (extend && (!shading.enabled() || depth >= shading.depth())) {
            return normal;
        }

        var actual = at(y);
        if (!safe(actual)) {
            return normal;
        }

        if (!extend) {
            if (depth < snowDepth) {
                return Blocks.SNOW_BLOCK.defaultBlockState();
            }

            if (depth <= fillerDepth) {
                if (depth == 0) {
                    return surface;
                }

                return supported(filler, y) ? filler : normal;
            }
        }
        else if (normal != null) {
            actual = normal;
        }

        if (extend && !actual.is(BlockTags.BASE_STONE_OVERWORLD)) {
            return normal;
        }

        if (shading.enabled() && depth < shading.depth() && (!band || treatment.rockFirst())) {
            if (!extend && rock == null && !shading.base().isEmpty()) {
                rock = resolve(shading.base());
            }

            var base = supported(rock, y) ? rock : actual;
            for (int i = 0; i < shading.mixes().size(); i++) {
                var rule = shading.mixes().get(i);
                if (!rule.enabled() || !matches(rule, base)) {
                    continue;
                }

                int bit = 1 << i;
                if ((evaluated & bit) == 0) {
                    evaluated |= bit;
                    if (rockTerrain == null && rule.conditions().distribution() != Distribution.NOISE) {
                        rockTerrain = new SurfaceTerrain(access.rtg$chunk(), Heightmap.Types.WORLD_SURFACE_WG,
                            access.rtg$random().sampler());
                    }

                    if (SurfaceRuntime.accepts(rule, rockTerrain, seed, x, z, sea)) {
                        accepted |= bit;
                        if (rule.palette() != null) {
                            if (rockMaterials == null) {
                                rockMaterials = new String[Integer.SIZE];
                            }

                            rockMaterials[i] = rule.material(seed, x, z);
                        }
                    }
                }

                if ((accepted & bit) != 0) {
                    String id = rule.palette() == null ? rule.block() : rockMaterials[i];
                    var result = regionalMaterial(shading, id, y);
                    if (result != null) {
                        return result;
                    }
                }
            }

            if (supported(rock, y)) {
                if (shading.dark() != null) {
                    return regionalMaterial(shading, shading.base(), y);
                }

                return rock;
            }
        }

        if (band) {
            var bed = beds[Math.floorMod(y + offset, beds.length)];
            return supported(bed, y) ? bed : normal;
        }

        if (extend || depth > Math.max(16, access.rtg$surfaceDepth())) {
            return normal;
        }

        return actual;
    }

    private BlockState regionalMaterial(TerrestrialSurface.Rock shading, String id, int y) {

        if (shading.dark() != null && isDark(y)) {
            var alternate = shading.dark().get(id);
            if (alternate != null) {
                var state = material(alternate, y);
                if (state != null) {
                    return state;
                }
            }
        }

        return material(id, y);
    }

    private boolean isDark(int y) {

        if (!transition) {
            return dark;
        }

        if (patches == null) {
            patches = new CoastalCliffStyle.PatchColumn();
        }

        return RockRegionSelector.family(selection, patches.sample(noise, x, y, z))
            == RockRegionSelector.Family.DARK;
    }

    private boolean supported(BlockState value, int y) {

        return SurfaceMaterial.supported(value, access.rtg$chunk(), pos.set(x, y, z), region);
    }

    private int snow(Snow snow) {

        var line = snow.line();
        if (!line.enabled()) {
            return 0;
        }

        double height = snow.height() + (snow.relative() ? sea : 0);
        if (snow.climate()) {
            height = line.coldSnowline();
        }

        if (top < height - line.edgeVariation()) {
            return 0;
        }

        double limit = line.maximumSlope();
        if (snow.variation() != 0) {
            limit += snow.variation() * OpenSimplex2S.noise2(seed ^ 0x534c4f50L, x / snow.scale(), z / snow.scale());
        }

        if (terrain.local().slope(x, z) > Math.tan(Math.toRadians(Math.clamp(limit, 0, 85)))) {
            return 0;
        }

        double edge = 0;
        if (line.edgeVariation() > 0) {
            edge = noise.getValue(x * 1.7, 47, z * 1.7);
        }

        if (snow.climate()) {
            double temperature = access.rtg$random().sampler().temperature().compute(
                new DensityFunction.SinglePointContext(x, 128, z));
            height = line.snowline(temperature, edge);
        }
        else {
            height += line.edgeVariation() * Math.clamp(edge * 2, -1, 1);
        }

        return top >= height && covered(snow, terrain, seed, x, z, sea) ? line.depth() : 0;
    }

    static boolean covered(Snow snow, SurfaceTerrain terrain, long seed, int x, int z, int sea) {

        var settings = snow.terrain();
        double suitability = .5;
        if (settings.distribution() != Distribution.NOISE) {
            suitability = settings.suitability(terrain, x, z, sea);
            if (suitability < 0) {
                return false;
            }

            if (settings.distribution() == Distribution.TERRAIN) {
                return suitability >= settings.minimumSuitability();
            }
        }

        double share = snow.coverage();
        if (share == 0 || share == 1) {
            return share == 1;
        }

        double detail = snow.detailStrength();
        double sample = OpenSimplex2S.noise2(seed ^ 0x534e4f57L, x / snow.patchScale(), z / snow.patchScale());
        if (detail > 0) {
            sample += detail * OpenSimplex2S.noise2(seed ^ 0x44455441L, x / snow.detailScale(), z / snow.detailScale());
        }

        // Approximate the quantiles of the combined fields while keeping the same patch centres.
        double cutoff = .24 * Math.log(share / (1 - share)) * Math.sqrt(1 + detail * detail);
        return SurfaceRuntime.blend(settings, suitability, cutoff - sample, detail);
    }
}
