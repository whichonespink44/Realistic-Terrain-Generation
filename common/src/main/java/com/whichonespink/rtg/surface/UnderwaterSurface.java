package com.whichonespink.rtg.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Underwater;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;
import com.whichonespink.rtg.surface.mixin.SurfaceDepthAccessor;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter;
import com.whichonespink.rtg.surface.water.WaterSurfaces;

/**
 * Evaluates only the outdoor bed. The inland painter arbitrates ownership before either treatment writes.
 */
public final class UnderwaterSurface {

    private final WorldGenLevel world;
    private final SurfaceBook book;
    private final int maximum;
    private final RegionalPainter painter;
    private SurfaceTerrain terrain;
    private SurfaceBleed blend;
    private boolean checkedBlend;

    private UnderwaterSurface(WorldGenLevel world, SurfaceBook book, int maximum, RegionalPainter painter) {

        this.world = world;
        this.book = book;
        this.maximum = maximum;
        this.painter = painter;
    }

    public static UnderwaterSurface create(WorldGenLevel world, SurfaceBook book) {

        var painter = book.variants() == null ? null : RegionalPainter.forWorld(world);
        int maximum = painter == null ? 0 : painter.reach();
        for (var features : book.features().values()) {
            var treatment = features.treatment();
            if (features.compilesGroundMixes()) {
                maximum = Math.max(maximum, treatment.shallows().reach());
            }
        }

        return maximum == 0 ? null : new UnderwaterSurface(world, book, maximum, painter);
    }

    public record Bed(BlockPos position, String biome, Underwater settings, RegionalSurfaces.Compiled selected) {

    }

    public Bed find(int x, int z) {

        int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        int water = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        return find(x, z, y, water, true);
    }

    public Bed find(int x, int z, int y, int water) {

        return find(x, z, y, water, false);
    }

    private Bed find(int x, int z, int y, int water, boolean outdoor) {

        int depth = water - y;
        if (depth < 1 || depth > maximum || y <= world.getMinY() || water + 1 >= world.getMaxY()) {
            return null;
        }

        var pos = new BlockPos(x, y, z);
        var holder = world.getBiome(pos);
        if (holder.is(BiomeTags.IS_OCEAN)) {
            return null;
        }

        String biome = holder.unwrapKey().orElseThrow().identifier().toString();
        if (SurfaceBleed.participates(biome)) {
            if (!checkedBlend) {
                blend = SurfaceBleed.create(world, world.getLevel().getChunkSource().getGenerator(), x, z);
                checkedBlend = true;
            }

            if (blend != null) {
                biome = blend.palette(biome, x, z);
            }
        }

        var selected = painter == null ? null : painter.select(biome, x, z);
        var features = selected == null ? book.features().get(biome) : selected.treatment().features();
        if (features == null || !features.compilesGroundMixes()) {
            return null;
        }

        var settings = features.treatment().shallows();
        if (depth > settings.reach() || (!outdoor && world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x,
            z) != water + 1)
            || !world.getBlockState(pos.above(depth + 1)).isAir()) {
            return null;
        }

        if (book.water().mode(biome, true) == WaterSurfaces.Mode.PRESERVE
            || holder.is(WaterSurfacePainter.PRESERVE_BEDS)) {
            return null;
        }

        // Reject ice, waterlogged blocks, lava and flowing water.
        for (int i = 1; i <= depth; i++) {
            var state = world.getBlockState(pos.above(i));
            if (!state.is(Blocks.WATER) || !state.getFluidState().isSource()) {
                return null;
            }
        }

        return new Bed(pos, biome, settings, selected);
    }

    private boolean eligible(BlockState state) {

        return TerrestrialColumn.safe(state) && WaterSurfacePainter.replaceable(state);
    }

    public boolean paint(Bed bed) {

        var pos = bed.position();
        var actual = world.getBlockState(pos);
        if (!eligible(actual)) {
            return false;
        }

        var base = bed.selected() == null ? book.base(bed.biome()) : bed.selected().treatment().base();
        var surface = base.top().isEmpty() ? actual : SurfaceMaterial.resolve(base.top());
        if (surface == null) {
            return false;
        }

        String filler = base.filler();
        int depth = base.depth();
        boolean matched = false;
        if (bed.settings().mixes()) {
            int x = pos.getX();
            int z = pos.getZ();
            var rules = bed.selected() == null ? book.rules(bed.biome()) : bed.selected().ground();
            for (var rule : rules) {
                if (!rule.enabled() || !TerrestrialColumn.matches(rule, surface)) {
                    continue;
                }

                if (terrain == null && rule.conditions().distribution() != TerrainConditions.Distribution.NOISE) {
                    terrain = SurfaceRuntime.snapshot(world, pos);
                }

                if (!SurfaceRuntime.accepts(rule, terrain, world.getSeed(), x, z, world.getSeaLevel())) {
                    continue;
                }

                var selected = SurfaceMaterial.resolve(rule.material(world.getSeed(), x, z));
                if (!SurfaceMaterial.supported(selected, world, pos, world)) {
                    continue;
                }

                surface = selected;
                matched = true;
                var options = rule.options();
                if (options != null) {
                    if (!options.filler().isEmpty()) {
                        filler = options.filler();
                    }

                    if (options.depth() >= 0) {
                        depth = options.depth();
                    }
                }

                break;
            }
        }

        if ((!matched && base.requiresMix()) || !SurfaceMaterial.supported(surface, world, pos, world)) {
            return false;
        }

        boolean fill = bed.settings().filler() && !filler.isEmpty() && depth != 0;
        if (!matched && base.top().isEmpty() && !fill) {
            return false;
        }

        if (fill) {
            if (depth < 0) {
                var system = world.getLevel().getChunkSource().randomState().surfaceSystem();
                depth = ((SurfaceDepthAccessor) (Object) system).rtg$depth(pos.getX(), pos.getZ());
            }

            boolean filled = fill(pos, surface, SurfaceMaterial.resolve(filler), depth);
            if (!filled && !matched && base.top().isEmpty()) {
                return false;
            }
        }

        world.setBlock(pos, surface, 2);
        return true;
    }

    private boolean fill(BlockPos pos, BlockState top, BlockState filler, int depth) {

        if (filler == null) {
            return false;
        }

        int span = 0;
        for (int i = 1; i <= depth && pos.getY() - i > world.getMinY(); i++) {
            var below = pos.below(i);
            if (!eligible(world.getBlockState(below)) || !SurfaceMaterial.supported(filler, world, below, world)
                || !SurfaceMaterial.supports(i == 1 ? top : filler, filler, world, below)) {
                break;
            }

            span = i;
        }

        for (int i = span; i > 0; i--) {
            world.setBlock(pos.below(i), filler, 2);
        }

        return span > 0;
    }
}
