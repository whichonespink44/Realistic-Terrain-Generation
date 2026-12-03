package com.whichonespink.rtg.surface.biome;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Blends beach and stony-shore painting palettes across one chunk without changing its stored biomes.
 * Nearby dry ocean columns can borrow a shore palette as well.
 *
 * <p>A lazily sampled geography halo supplies distances to each shore type. Seeded texture turns those
 * distances into patches, while ocean channels can't connect otherwise separate shores. Choices are retained
 * only by this chunk's instance. Forced-biome previews disable the blend.
 *
 * <p>The surface mixins use the painter and donor set together so native biome conditions can select either
 * palette. Other painters can request the same choice through palette().
 */
public final class SurfaceBleed {

    public static final ThreadLocal<SurfaceBleed> CURRENT = new ThreadLocal<>();
    private static final int CELL = 4;
    private static final int REACH = 24;
    private static final int HALO = REACH + CELL;
    private static final int SIDE = (16 + 2 * HALO) / CELL;
    private static final int NO_PATCH = 1;
    private static final int FIRST = 2;
    private static final int SECOND = 3;

    private static final int OCEAN = 4;
    private static final int FAR = REACH + CELL;
    private static final int DRY_OCEAN_REACH = 12;

    private record Pair(ResourceKey<Biome> first, ResourceKey<Biome> second) {

        int kind(String id) {

            if (first.identifier().toString().equals(id)) {
                return FIRST;
            }

            if (second.identifier().toString().equals(id)) {
                return SECOND;
            }

            return NO_PATCH;
        }
    }

    private static final Pair SHORES = new Pair(Biomes.BEACH, Biomes.STONY_SHORE);
    private final SurfaceGeography geography;
    private final Climate.Sampler sampler;
    private final long seed;
    private final int originX;
    private final int originZ;
    private final int sea;
    private final Holder<Biome> first;
    private final Holder<Biome> second;
    private byte[] kind;
    private byte[] firstDistance;
    private byte[] secondDistance;
    private byte[] oceanChoices;
    private final ChunkAccess chunk;
    private byte[] choices;

    private SurfaceBleed(WorldGenLevel level, SurfaceGeography geography, Climate.Sampler sampler, ChunkAccess chunk) {

        this.geography = geography;
        this.sampler = sampler;
        seed = level.getSeed();
        sea = level.getSeaLevel();
        this.chunk = chunk;
        originX = chunk.getPos().getMinBlockX();
        originZ = chunk.getPos().getMinBlockZ();
        var biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
        first = biomes.getOrThrow(SHORES.first());
        second = biomes.getOrThrow(SHORES.second());
    }

    public static SurfaceBleed create(WorldGenLevel level, ChunkGenerator generator, int x, int z) {

        if (!GenerationProtection.active(generator)) {
            return null;
        }

        return create(level, generator, level.getChunk(x >> 4, z >> 4));
    }

    public static SurfaceBleed create(WorldGenLevel level, ChunkGenerator generator, ChunkAccess chunk) {

        if (!GenerationProtection.active(
            generator) || !(generator.getBiomeSource() instanceof SurfaceGeography geography)
            || geography.forcedSurfaceBiome()) {
            return null;
        }

        return new SurfaceBleed(level, geography, level.getLevel().getChunkSource().randomState().sampler(), chunk);
    }

    public boolean relevant(Set<Holder<Biome>> possible) {

        if (possible == null || possible.contains(first) || possible.contains(second)) {
            return true;
        }

        for (var biome : possible) {
            if (biome.is(BiomeTags.IS_OCEAN)) {
                return true;
            }
        }

        return false;
    }

    public Set<Holder<Biome>> withDonors(Set<Holder<Biome>> possible) {

        if (possible == null || (possible.contains(first) && possible.contains(second))) {
            return possible;
        }

        var expanded = new HashSet<>(possible);
        expanded.add(first);
        expanded.add(second);
        return expanded;
    }

    public Function<BlockPos, Holder<Biome>> painter(Function<BlockPos, Holder<Biome>> original) {

        return new Painter(this, original);
    }

    private record Painter(SurfaceBleed blend, Function<BlockPos, Holder<Biome>> original)
        implements Function<BlockPos, Holder<Biome>> {

        @Override
        public Holder<Biome> apply(BlockPos pos) {

            var biome = original.apply(pos);
            if (pos.getY() < blend.sea - 20) {
                return biome;
            }

            boolean ocean = biome.is(BiomeTags.IS_OCEAN);
            if (!ocean && !biome.is(SHORES.first()) && !biome.is(SHORES.second())) {
                return biome;
            }

            return switch (blend.choice(pos.getX(), pos.getZ(), ocean)) {
                case FIRST -> blend.first;
                case SECOND -> blend.second;
                default -> biome;
            };
        }
    }

    public String palette(String biome, int x, int z) {

        if (!participates(biome) && !oceanId(biome)) {
            return biome;
        }

        return switch (choice(x, z, oceanId(biome))) {
            case FIRST -> SHORES.first().identifier().toString();
            case SECOND -> SHORES.second().identifier().toString();
            default -> biome;
        };
    }

    private static boolean oceanId(String id) {

        return id.equals("minecraft:ocean") || (id.startsWith("minecraft:") && id.endsWith("_ocean"));
    }

    public static boolean participates(String biome) {

        return SHORES.kind(biome) != NO_PATCH;
    }

    public boolean inTransition(String biome, int x, int z) {

        if (!participates(biome) && !oceanId(biome)) {
            return false;
        }

        return choice(x, z, oceanId(biome)) != NO_PATCH;
    }

    private int choice(int x, int z, boolean ocean) {

        int dx = x - originX;
        int dz = z - originZ;
        if (dx < 0 || dz < 0 || dx >= 16 || dz >= 16) {
            return NO_PATCH;
        }

        int column = dx + dz * 16;
        if (ocean) {
            if (oceanChoices == null) {
                oceanChoices = new byte[256];
            }

            if (oceanChoices[column] == 0 && !dryCoastalTop(x, z)) {
                oceanChoices[column] = NO_PATCH;
            }

            if (oceanChoices[column] != 0) {
                return oceanChoices[column];
            }
        }

        if (choices == null) {
            prepare();
        }

        byte[] selected = ocean ? oceanChoices : choices;
        if (selected[column] == 0) {
            selected[column] = (byte) pick(x, z, dx + HALO, dz + HALO, ocean);
        }

        return selected[column];
    }

    private boolean dryCoastalTop(int x, int z) {

        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        if (top < sea - 1 || top > sea + 8) {
            return false;
        }

        var state = chunk.getBlockState(new BlockPos(x, top, z));
        return state.isSolidRender() && state.getFluidState().isEmpty();
    }

    private void prepare() {

        choices = new byte[256];
        kind = new byte[SIDE * SIDE];
        for (int z = 0; z < SIDE; z++) {
            for (int x = 0; x < SIDE; x++) {
                int bx = originX - HALO + CELL * x + CELL / 2;
                int bz = originZ - HALO + CELL * z + CELL / 2;
                String id = geography.naturalSurfaceBiome(bx, bz, sampler);
                kind[z * SIDE + x] = (byte) (oceanId(id) ? OCEAN : SHORES.kind(id));
            }
        }

        firstDistance = distances(FIRST);
        secondDistance = distances(SECOND);
    }

    private byte[] distances(int donor) {

        var steps = new byte[kind.length];
        Arrays.fill(steps, (byte) FAR);
        var queue = new ArrayDeque<Integer>();
        for (int i = 0; i < kind.length; i++) {
            if (kind[i] == donor) {
                steps[i] = 0;
                queue.add(i);
            }
        }

        while (!queue.isEmpty()) {
            int i = queue.removeFirst();
            if (i % SIDE > 0) {
                spread(i, i - 1, steps, queue);
            }

            if (i % SIDE < SIDE - 1) {
                spread(i, i + 1, steps, queue);
            }

            if (i >= SIDE) {
                spread(i, i - SIDE, steps, queue);
            }

            if (i < kind.length - SIDE) {
                spread(i, i + SIDE, steps, queue);
            }
        }

        return steps;
    }

    private void spread(int from, int to, byte[] steps, ArrayDeque<Integer> queue) {

        // Ocean may borrow from land, but a channel can't connect otherwise separate shores.
        if (kind[to] == NO_PATCH || (kind[from] == OCEAN && kind[to] != OCEAN)) {
            return;
        }

        int next = steps[from] + CELL;
        if (next < steps[to]) {
            steps[to] = (byte) next;
            queue.add(to);
        }
    }

    private double interpolate(byte[] field, int x, int z) {

        int i = x / CELL + z / CELL * SIDE;
        double fx = x % CELL / (double) CELL;
        double fz = z % CELL / (double) CELL;
        double near = field[i] * (1 - fx) + field[i + 1] * fx;
        double far = field[i + SIDE] * (1 - fx) + field[i + SIDE + 1] * fx;
        return near * (1 - fz) + far * fz;
    }

    private int pick(int x, int z, int dx, int dz, boolean ocean) {

        int local = kind[dx / CELL + dz / CELL * SIDE];
        if (local == NO_PATCH || (!ocean && local == OCEAN)) {
            return NO_PATCH;
        }

        double firstReach = interpolate(firstDistance, dx - CELL / 2, dz - CELL / 2);
        double secondReach = interpolate(secondDistance, dx - CELL / 2, dz - CELL / 2);
        if (ocean && Math.min(firstReach, secondReach) > DRY_OCEAN_REACH) {
            return NO_PATCH;
        }

        if (Math.max(firstReach, secondReach) > REACH) {
            if (!ocean) {
                return NO_PATCH;
            }

            return firstReach < secondReach ? FIRST : SECOND;
        }

        // Broad outcrops carry the transition, with smaller chips around their margins.
        double bias = (secondReach - firstReach) / REACH;
        double outcrops = OpenSimplex2S.noise2(seed ^ 0x53484f52454cL, x / 12.0, z / 12.0);
        double clumps = OpenSimplex2S.noise2(seed ^ 0x5041544348L, x / 5.0, z / 5.0);
        double flecks = OpenSimplex2S.noise2(seed ^ 0x464c45434bL, x / 1.8, z / 1.8);
        double texture = 0.68 * outcrops + 0.20 * clumps + 0.12 * flecks;
        return bias * Math.abs(bias) + texture >= 0 ? FIRST : SECOND;
    }
}
