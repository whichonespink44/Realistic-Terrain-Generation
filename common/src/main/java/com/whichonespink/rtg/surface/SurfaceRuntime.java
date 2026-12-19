package com.whichonespink.rtg.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;

/**
 * Resolves the active surface book and extends inherited ground at the end of native surface generation.
 * Attached authoring settings take precedence over the configured-feature payload.
 *
 * <p>Each column uses the first eligible mix in its biome's ordered list, with noise derived from the world
 * seed and rule ID. Shore blending can supply a different painting palette without changing stored biomes.
 * Replacement stays at the existing ground position, skips block entities and checks support for falling blocks.
 *
 * <p>The registered feature carries the book through worldgen registries. Its place method does nothing
 * because the surface and decoration hooks call the relevant painters directly.
 */
public final class SurfaceRuntime {

    public static final ResourceKey<ConfiguredFeature<?, ?>> KEY = ResourceKey.create(Registries.CONFIGURED_FEATURE,
        Rtg.id("surface_rules"));

    public static void register() {

        Registry.register(BuiltInRegistries.FEATURE, Rtg.id("surface_rules"),
            new Feature<SurfaceBook>(SurfaceBook.CODEC) {
                public boolean place(FeaturePlaceContext<SurfaceBook> c) {

                    return false;
                }
            });
    }

    public static SurfaceBook book(WorldGenLevel world, ChunkGenerator generator) {

        if (!GenerationIdentity.rtg(generator)) {
            return SurfaceBook.empty();
        }

        if (generator.getBiomeSource() instanceof com.whichonespink.rtg.biome.RtgBiomeSource source
            && source.authoring() != null) {
            return source.authoring().surface().ground();
        }

        return world.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).get(
            com.whichonespink.rtg.generation.GenerationIdentity.key(generator, KEY)).map(
            h -> h.value().config() instanceof SurfaceBook s ? s : SurfaceBook.empty()).orElse(SurfaceBook.empty());
    }

    public static double noise(long seed, SurfaceBook.Rule rule, int x, int z) {

        long n = GenerationSeed.derive(seed, rule.id(), 0, 0);
        return OpenSimplex2S.noise2(n, x / rule.scale(),
            z / rule.scale()) + rule.detailStrength() * OpenSimplex2S.noise2(n ^ 0x53465243L, x / rule.detailScale(),
            z / rule.detailScale());
    }

    public static boolean matches(SurfaceBook.Rule r, double n) {

        return switch (r.selection()) {
            case BELOW -> n < r.low();
            case ABOVE -> n > r.high();
            case OUTSIDE -> n < r.low() || n > r.high();
        };
    }

    static boolean accepts(SurfaceBook.Rule rule, SurfaceTerrain terrain, long seed, int x, int z, int seaLevel) {

        var settings = rule.conditions();
        if (settings.distribution() == Distribution.NOISE) {
            return matches(rule, noise(seed, rule, x, z));
        }

        double suitability = settings.suitability(terrain, x, z, seaLevel);
        if (suitability < 0) {
            return false;
        }

        if (settings.distribution() == Distribution.TERRAIN) {
            return suitability >= settings.minimumSuitability();
        }

        double sample = noise(seed, rule, x, z);
        if (settings.influence() == 0 || suitability == .5) {
            return matches(rule, sample);
        }

        // Shift the patch edge, retaining some noise even at full terrain influence.
        double margin = switch (rule.selection()) {
            case BELOW -> rule.low() - sample;
            case ABOVE -> sample - rule.high();
            case OUTSIDE -> Math.max(rule.low() - sample, sample - rule.high());
        };
        return blend(settings, suitability, margin, rule.detailStrength());
    }

    static boolean blend(TerrainConditions settings, double suitability, double margin, double detailStrength) {

        double blend = .9 * settings.influence();
        return (1 - blend) * margin / (1 + detailStrength) + blend * (suitability - .5) > 0;
    }

    static SurfaceTerrain snapshot(WorldGenLevel world, BlockPos origin) {

        return new SurfaceTerrain(world.getChunk(origin), Heightmap.Types.OCEAN_FLOOR_WG,
            world.getLevel().getChunkSource().randomState().sampler());
    }

    public static void paintExtensions(WorldGenLevel world, ChunkAccess chunk, SurfaceBook book, SurfaceBleed blend) {

        var painter = book.variants() == null ? null : RegionalPainter.forWorld(world);
        boolean active = painter != null && painter.extensions();
        SurfaceTerrain terrain = null;
        if (painter != null && painter.terrain()) {
            terrain = new SurfaceTerrain(chunk, Heightmap.Types.OCEAN_FLOOR_WG,
                world.getLevel().getChunkSource().randomState().sampler());
        }

        for (var entry : book.biomes().entrySet()) {
            var settings = book.features().get(entry.getKey());
            if (settings == null || settings.treatment().mode() != Mode.EXTEND) {
                continue;
            }

            for (var rule : entry.getValue()) {
                if (!rule.enabled()) {
                    continue;
                }

                active = true;
                if (terrain == null && rule.conditions().distribution() != Distribution.NOISE) {
                    // Capture heights before any replacement can change the heightmap.
                    terrain = new SurfaceTerrain(chunk, Heightmap.Types.OCEAN_FLOOR_WG,
                        world.getLevel().getChunkSource().randomState().sampler());
                    break;
                }
            }

            if (terrain != null) {
                break;
            }
        }

        if (!active) {
            return;
        }

        var position = new BlockPos.MutableBlockPos();
        int ox = chunk.getPos().getMinBlockX();
        int oz = chunk.getPos().getMinBlockZ();
        for (int z = oz; z < oz + 16; z++) {
            for (int x = ox; x < ox + 16; x++) {
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (y <= world.getMinY() || y >= world.getMaxY()) {
                    continue;
                }

                position.set(x, y, z);
                var state = chunk.getBlockState(position);
                if (!TerrestrialColumn.safe(state) || !chunk.getBlockState(position.above()).isAir()) {
                    continue;
                }

                String biome = world.getBiome(position).unwrapKey().orElseThrow().identifier().toString();
                if (blend != null) {
                    biome = blend.palette(biome, x, z);
                }

                var selected = painter == null ? null : painter.select(biome, x, z);
                var settings = selected == null ? book.features().get(biome) : selected.treatment().features();
                if (settings == null || settings.treatment().mode() != Mode.EXTEND) {
                    continue;
                }

                String material = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                var rules = selected == null ? book.rules(biome) : selected.extensions();
                for (var rule : rules) {
                    if (!rule.enabled() || rule.target() == Target.SELECTED && !rule.ground().contains(material)) {
                        continue;
                    }

                    if (rule.target() == Target.BASE) {
                        var base = selected == null ? book.base(biome) : selected.treatment().base();
                        if (!base.top().equals(material)) {
                            continue;
                        }
                    }

                    if (rule.target() == Target.ANY && !natural(state)) {
                        continue;
                    }

                    if (accepts(rule, terrain, world.getSeed(), x, z, world.getSeaLevel())
                        && extend(world, position.immutable(), rule)) {
                        break;
                    }
                }
            }
        }
    }

    public static void paintWaterEdges(WorldGenLevel world, BlockPos origin, SurfaceBook book) {

        var blend = SurfaceBleed.create(world, world.getLevel().getChunkSource().getGenerator(), origin.getX(),
            origin.getZ());
        var shallows = book.water().active() ? null : UnderwaterSurface.create(world, book);
        if (blend == null && shallows == null) {
            return;
        }

        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int bx = origin.getX() + x, bz = origin.getZ() + z;
                if (!DecorationWorldAccess.safe(world, new BlockPos(bx, 64, bz))) {
                    continue;
                }

                int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz) - 1;
                for (int y = top; y >= Math.max(world.getMinY() + 1, top - 128); y--) {
                    var position = new BlockPos(bx, y, bz);
                    if (!DecorationWorldAccess.safe(world, position.above())) {
                        break;
                    }

                    var state = world.getBlockState(position);
                    if (state.isAir()) {
                        continue;
                    }

                    if (!state.getFluidState().isEmpty()) {
                        // With inland painting disabled there is no later bed pass.
                        if (shallows != null) {
                            var bed = shallows.find(bx, bz);
                            if (bed != null) {
                                shallows.paint(bed);
                            }
                        }

                        break;
                    }

                    if (!world.getBlockState(position.above()).isAir()) {
                        break;
                    }

                    if (blend != null && state.is(Blocks.GRASS_BLOCK) && y >= world.getSeaLevel() - 1) {
                        paintDryOceanGrass(world, position, book, blend);
                    }

                    break;
                }
            }
        }
    }

    private static boolean natural(BlockState state) {

        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.TERRACOTTA)
            || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.GRAVEL) || state.is(Blocks.SNOW_BLOCK);
    }

    static boolean extend(WorldGenLevel world, BlockPos position, SurfaceBook.Rule rule) {

        var support = world.getBlockState(position.below());
        var surface = SurfaceMaterial.resolve(rule.material(world.getSeed(), position.getX(), position.getZ()));
        if (!SurfaceMaterial.supported(surface, world, position, world)
            || !TerrestrialColumn.safe(world.getBlockState(position))) {
            return false;
        }

        var options = rule.options();
        int span = 0;
        BlockState filler = null;
        if (options != null && options.overridesFiller()) {
            String first = BuiltInRegistries.BLOCK.getKey(support.getBlock()).toString();
            boolean known = support.is(Blocks.DIRT) || options.eligibleFiller().contains(first);
            if (known && TerrestrialColumn.safe(support)) {
                int limit = options.depth() < 0 ? 16 : options.depth();
                String id = options.filler().isEmpty() ? first : options.filler();
                filler = SurfaceMaterial.resolve(id);
                for (int i = 1; i <= limit && position.getY() - i > world.getMinY(); i++) {
                    var below = position.below(i);
                    var old = world.getBlockState(below);
                    String name = BuiltInRegistries.BLOCK.getKey(old.getBlock()).toString();
                    if (!TerrestrialColumn.safe(old) || !old.is(Blocks.DIRT)
                        && !options.eligibleFiller().contains(name)) {
                        break;
                    }

                    if (!SurfaceMaterial.supported(filler, world, below, world)
                        || !SurfaceMaterial.supports(i == 1 ? surface : filler, filler, world, below)) {
                        return false;
                    }

                    span = i;
                }
            }
        }

        for (int i = span; i > 0; i--) {
            world.setBlock(position.below(i), filler, 2);
        }

        world.setBlock(position, surface, 2);
        return true;
    }

    private static void paintDryOceanGrass(WorldGenLevel world, BlockPos position, SurfaceBook book,
                                           SurfaceBleed blend) {

        var biome = world.getBiome(position);
        if (!biome.is(BiomeTags.IS_OCEAN)) {
            return;
        }

        String id = biome.unwrapKey().orElseThrow().identifier().toString();
        if (blend.inTransition(id, position.getX(), position.getZ())
            || book.hasActiveBase(id) && !book.base(id).top().isEmpty()) {
            return;
        }

        if (world.getBlockState(position.below()).isSolidRender()) {
            world.setBlock(position, Blocks.SAND.defaultBlockState(), 2);
        }
    }

}
