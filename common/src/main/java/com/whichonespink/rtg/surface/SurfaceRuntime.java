package com.whichonespink.rtg.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;

/**
 * Resolves the active surface book and paints exposed ground mixes before native features and recipe decoration.
 * Attached authoring settings take precedence over the configured-feature payload.
 *
 * <p>Each column uses the first eligible mix in its biome's ordered list, with noise derived from the world
 * seed and rule ID. Shore blending can supply a different painting palette without changing stored biomes.
 * Replacement stays at the existing ground position, skips block entities and checks support for falling blocks.
 *
 * <p>The registered feature carries the book through worldgen registries. Its place method doesn'thing
 * because the decoration hook calls this painter directly.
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
        double blend = .9 * settings.influence();
        return (1 - blend) * margin / (1 + rule.detailStrength()) + blend * (suitability - .5) > 0;
    }

    private static SurfaceTerrain snapshot(WorldGenLevel world, BlockPos origin) {

        return new SurfaceTerrain(world.getChunk(origin), Heightmap.Types.OCEAN_FLOOR_WG,
            world.getLevel().getChunkSource().randomState().sampler());
    }

    public static void paint(WorldGenLevel world, BlockPos origin, SurfaceBook book) {

        paintGround(world, origin, book);
    }

    private static void paintGround(WorldGenLevel world, BlockPos origin, SurfaceBook book) {

        var blend = SurfaceBleed.create(world, world.getLevel().getChunkSource().getGenerator(), origin.getX(),
            origin.getZ());
        if (book.biomes().isEmpty() && blend == null) {
            return;
        }

        SurfaceColumns columns = null;
        SurfaceTerrain terrain = null;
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
                        break;
                    }

                    if (!world.getBlockState(position.above()).isAir()) {
                        break;
                    }

                    // Explicit ground IDs determine eligibility. Never overwrite a block entity.
                    if (state.hasBlockEntity()) {
                        break;
                    }

                    String biome = world.getBiome(position.above()).unwrapKey().orElseThrow().identifier().toString();
                    var features = book.features().get(biome);
                    if (features != null && features.cover().enabled()) {
                        if (columns == null) {
                            if (terrain == null) {
                                terrain = snapshot(world, origin);
                            }

                            columns = new SurfaceColumns(terrain.local(),
                                world.getLevel().getChunkSource().randomState().getOrCreateNoise(
                                    Noises.SURFACE));
                        }

                        if (columns.exposed(features.cover(), bx, bz, world.getSeaLevel())) {
                            break;
                        }
                    }

                    if (blend != null) {
                        biome = blend.palette(biome, bx, bz);
                    }

                    String material = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    boolean mixed = false;
                    for (var rule : book.rules(biome)) {
                        if (!rule.enabled() || !rule.ground().contains(material)) {
                            continue;
                        }

                        if (terrain == null && rule.conditions().distribution() != Distribution.NOISE) {
                            terrain = snapshot(world, origin);
                        }

                        if (accepts(rule, terrain, world.getSeed(), bx, bz, world.getSeaLevel())
                            && paintMix(world, position, rule)) {
                            mixed = true;
                            break;
                        }
                    }

                    if (!mixed && blend != null && state.is(Blocks.GRASS_BLOCK) && y >= world.getSeaLevel() - 1) {
                        paintDryOceanGrass(world, position, book, blend);
                    }

                    break;
                }
            }
        }
    }

    private static boolean paintMix(WorldGenLevel world, BlockPos position, SurfaceBook.Rule rule) {

        var id = Identifier.parse(rule.block());
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            return false;
        }

        var replacement = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        if (replacement.getBlock() instanceof FallingBlock && !world.getBlockState(
            position.below()).isSolidRender()) {
            return false;
        }

        world.setBlock(position, replacement, 2);
        return true;
    }

    private static void paintDryOceanGrass(WorldGenLevel world, BlockPos position, SurfaceBook book,
                                           SurfaceBleed blend) {

        var biome = world.getBiome(position);
        if (!biome.is(BiomeTags.IS_OCEAN)) {
            return;
        }

        String id = biome.unwrapKey().orElseThrow().identifier().toString();
        if (!book.base(id).top().isEmpty() || blend.inTransition(id, position.getX(), position.getZ())) {
            return;
        }

        if (world.getBlockState(position.below()).isSolidRender()) {
            world.setBlock(position, Blocks.SAND.defaultBlockState(), 2);
        }
    }

}
