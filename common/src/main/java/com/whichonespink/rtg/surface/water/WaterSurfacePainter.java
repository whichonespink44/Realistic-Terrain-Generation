package com.whichonespink.rtg.surface.water;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverColumns;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.UnderwaterSurface;
import com.whichonespink.rtg.surface.biome.SurfaceBiomeWindow;
import com.whichonespink.rtg.surface.biome.SurfaceGeography;

/**
 * Paints inland water beds and nearby dry banks, returning painted bank sites for decoration placement.
 * WaterSurfaces supplies palettes and policies, including biome-tag preservation and explicit paint overrides.
 *
 * <p>A 32-block-wide snapshot provides an eight-block halo around the central chunk. Reads are checked for
 * worldgen safety and only central columns are written. Natural geography determines inland eligibility,
 * while visible biomes choose treatments. River-labelled banks can borrow a nearby dry-land palette.
 * Covered river beds use a bounded water scan beneath the heightmap surface and the same bed treatments.
 *
 * <p>Seeded noise controls coverage and materials without consuming decoration randomness. Replacement stops
 * at non-replaceable blocks and checks support for falling materials. Treatment caches belong to one call,
 * so settings and registry tags aren't retained across worlds or reloads.
 */
public final class WaterSurfacePainter {

    public record BankSite(BlockPos pos, String biome) {

    }

    private record Column(int ground, int water, String biome, boolean inland) {

        boolean wet() {

            return water != Integer.MIN_VALUE;
        }
    }

    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> PRESERVE_BEDS = net.minecraft.tags.TagKey.create(
        net.minecraft.core.registries.Registries.BIOME, Identifier.fromNamespaceAndPath("rtg", "preserve_water_beds"));
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> PRESERVE_BANKS = net.minecraft.tags.TagKey.create(
        net.minecraft.core.registries.Registries.BIOME, Identifier.fromNamespaceAndPath("rtg", "preserve_water_banks"));

    public static WaterSurfaces.Treatment treatment(WorldGenLevel world, WaterSurfaces settings, String biome,
                                                    boolean bed) {

        boolean tagged = world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).get(
            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                Identifier.parse(biome))).map(h -> h.is(bed ? PRESERVE_BEDS : PRESERVE_BANKS)).orElse(false);
        return settings.effective(biome, bed, tagged);
    }

    public static boolean nonMarine(String biome) {

        return !biome.contains("ocean") && !biome.endsWith(":beach") && !biome.endsWith(
            ":snowy_beach") && !biome.endsWith(":stony_shore");
    }

    public static List<BankSite> paint(WorldGenLevel world, BlockPos origin, WaterSurfaces settings) {

        return paintConfigured(world, origin, settings, null);
    }

    public static List<BankSite> paint(WorldGenLevel world, BlockPos origin, SurfaceBook book) {

        return paintConfigured(world, origin, book.water(), UnderwaterSurface.create(world, book));
    }

    private static List<BankSite> paintConfigured(WorldGenLevel world, BlockPos origin, WaterSurfaces settings,
                                                  UnderwaterSurface shallows) {

        if (!settings.active()) {
            return List.of();
        }

        var climate = world.getLevel().getChunkSource().randomState().sampler();
        var source = world.getLevel().getChunkSource().getGenerator().getBiomeSource();

        // Only natural biome names are cell-constant. Visible biome zoom remains block-specific.
        SurfaceBiomeWindow natural;
        if (source instanceof SurfaceGeography geography) {
            natural = new SurfaceBiomeWindow(origin.getX() - 8, origin.getZ() - 8, 32,
                geography.naturalSurfaceBiomeCellSize(), (x, z) -> geography.naturalSurfaceBiome(x, z, climate));
        }
        else {
            natural = null;
        }

        return paint(world, origin, settings, (x, z) -> {
            if (source instanceof SurfaceGeography geography) {
                boolean land = nonMarine(natural.get(x, z));
                if (land || geography.forcedSurfaceBiome()) {
                    return land;
                }

                return river(visibleBiome(world, x, z));
            }

            return nonMarine(visibleBiome(world, x, z));
        }, source instanceof SurfaceGeography geography && geography.forcedSurfaceBiome(), shallows);
    }

    private static String visibleBiome(WorldGenLevel world, int x, int z) {

        var key = world.getBiome(new BlockPos(x, 128, z)).unwrapKey();
        return key.isPresent() ? key.get().identifier().toString() : "";
    }

    /**
     * Explicit geography predicate also permits deterministic fixtures without altering the world's generator.
     */
    public static List<BankSite> paint(WorldGenLevel world, BlockPos origin, WaterSurfaces settings,
                                       BiPredicate<Integer, Integer> inland) {

        return paint(world, origin, settings, inland, false);
    }

    public static boolean geographyEligible(boolean inland, boolean forced, WaterSurfaces settings, String biome,
                                            boolean bed) {

        return inland || (forced && settings.mode(biome, bed) == WaterSurfaces.Mode.PAINT);
    }

    public static List<BankSite> paint(WorldGenLevel world, BlockPos origin, WaterSurfaces settings,
                                       BiPredicate<Integer, Integer> inland, boolean forced) {

        return paint(world, origin, settings, inland, forced, null);
    }

    static List<BankSite> paint(WorldGenLevel world, BlockPos origin, WaterSurfaces settings,
                                BiPredicate<Integer, Integer> inland, boolean forced, UnderwaterSurface shallows) {

        var sites = new ArrayList<BankSite>();

        // Call-local: settings and registry tags can't leak between worlds or reloads.
        var beds = new HashMap<String, WaterSurfaces.Treatment>();
        var banks = new HashMap<String, WaterSurfaces.Treatment>();
        int minX = origin.getX() - 8, minZ = origin.getZ() - 8;
        var columns = new Column[32][32];
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                columns[x][z] = column(world, minX + x, minZ + z, inland, forced);
            }
        }

        var frame = ChunkDecorationContext.CURRENT.get();
        UndergroundRiverColumns undergroundColumns;
        if (frame != null && frame.level == world) {
            if (frame.riverColumns == null) {
                frame.riverColumns = new UndergroundRiverColumns(world, frame.origin);
            }

            undergroundColumns = frame.riverColumns;
        }
        else {
            undergroundColumns = new UndergroundRiverColumns(world, origin);
        }

        for (int x = 8; x < 24; x++) {
            for (int z = 8; z < 24; z++) {
                var c = columns[x][z];
                int bx = minX + x, bz = minZ + z;
                var underground = undergroundColumns.column(bx, bz);
                if (underground != null) {
                    paintUndergroundBed(world, underground, settings, beds);
                }

                if (c == null) {
                    if (shallows != null) {
                        var bed = shallows.find(bx, bz);
                        if (bed != null) {
                            shallows.paint(bed);
                        }
                    }

                    continue;
                }

                if (c.wet()) {
                    UnderwaterSurface.Bed bed = null;
                    if (shallows != null) {
                        bed = shallows.find(bx, bz, c.ground, c.water);
                    }

                    boolean inlandBed = geographyEligible(c.inland, forced, settings, c.biome, true);
                    if (!inlandBed) {
                        if (bed != null) {
                            shallows.paint(bed);
                        }

                        continue;
                    }

                    var policy = settings.mode(c.biome, true);
                    boolean automatic = bed != null && policy == WaterSurfaces.Mode.AUTOMATIC;
                    boolean first = automatic && bed.settings().terrestrialFirst();
                    if (first && shallows.paint(bed)) {
                        continue;
                    }

                    boolean painted = paintColumn(world, new BlockPos(bx, c.ground, bz),
                        beds.computeIfAbsent(c.biome, b -> treatment(world, settings, b, true)), "bed", 1,
                        !settings.bedOverrides().containsKey(c.biome));
                    if (!painted && automatic && !first) {
                        shallows.paint(bed);
                    }

                    continue;
                }

                String biome = c.biome;

                // River labels do not define the banks' palette. Use nearest dry land when necessary.
                if (river(biome)) {
                    int best = 999;
                    for (int dx = -8; dx <= 8; dx++) {
                        for (int dz = -8; dz <= 8; dz++) {
                            int nx = x + dx, nz = z + dz;
                            if (nx < 0 || nx >= 32 || nz < 0 || nz >= 32) {
                                continue;
                            }

                            var land = columns[nx][nz];
                            int d = dx * dx + dz * dz;
                            if (land != null && !land.wet() && !river(land.biome) && d < best) {
                                best = d;
                                biome = land.biome;
                            }
                        }
                    }
                }

                if (!geographyEligible(c.inland, forced, settings, biome, false)) {
                    continue;
                }

                var bank = banks.computeIfAbsent(biome, b -> treatment(world, settings, b, false));
                if (!bank.enabled()) {
                    continue;
                }

                double distance = Double.POSITIVE_INFINITY;
                for (int dx = -bank.reach(); dx <= bank.reach(); dx++) {
                    for (int dz = -bank.reach(); dz <= bank.reach(); dz++) {
                        double d = Math.sqrt(dx * dx + dz * dz);
                        if (d > bank.reach()) {
                            continue;
                        }

                        var water = columns[x + dx][z + dz];
                        if (water != null && water.wet() && geographyEligible(water.inland, forced, settings, biome,
                            false) && c.ground >= water.water && c.ground - water.water <= bank.height()) {
                            distance = Math.min(distance, d);
                        }
                    }
                }

                if (Double.isFinite(distance)) {
                    boolean continuous = bank.bankShape().continuous();
                    if (continuous && distance > bankWidth(world.getSeed(), bank, bx, bz)) {
                        continue;
                    }

                    double fade = continuous ? 1 : 1 - .65 * (distance - 1) / Math.max(1, bank.reach() - 1);

                    // Retain natural lake-shore stretches unless the author explicitly requests full continuous coverage.
                    // Only dry bank painting changes. Submerged coverage and river palettes remain intact.
                    var source = world.getLevel().getChunkSource().getGenerator().getBiomeSource();
                    if (!(continuous && bank.coverage() == 1) && source instanceof SurfaceGeography geography) {
                        double lake = geography.lakeShoreStrength(bx, bz,
                            world.getLevel().getChunkSource().randomState().sampler());
                        if (lake > 0) {
                            double shore = OpenSimplex2S.noise2(
                                GenerationSeed.derive(world.getSeed(), "water/lake-shore", 0, 0), bx / 48.0, bz / 48.0);
                            if (!lakeShoreAllowed(bank, lake, shore)) {
                                continue;
                            }
                        }
                    }

                    var position = new BlockPos(bx, c.ground, bz);
                    if (paintColumn(world, position, bank, "bank", fade)) {
                        sites.add(new BankSite(position.above(), biome));
                    }
                }
            }
        }

        return List.copyOf(sites);
    }

    /**
     * World-coordinate noise: independent of palette, with no chunk-local random state.
     */
    public static double bankWidth(long seed, WaterSurfaces.Treatment t, int x, int z) {

        var shape = t.bankShape();
        double minimum = Math.min(shape.minWidth(), t.reach());
        double n = Math.clamp(
            (OpenSimplex2S.noise2(GenerationSeed.derive(seed, "water/bank-width", 0, 0), x / shape.scale(),
                z / shape.scale()) + 1) * .5, 0, 1);
        return minimum + (t.reach() - minimum) * n;
    }

    /**
     * Full continuous coverage overrides aesthetic lake gaps, not extent or terrain safety.
     */
    public static boolean lakeShoreAllowed(WaterSurfaces.Treatment bank, double lake, double shore) {

        return bank.bankShape().continuous() && bank.coverage() == 1 || lake <= 0 || shore >= -.12 + (lake - 1) * 2;
    }

    private static boolean river(String b) {

        return b.equals("minecraft:river") || b.equals("minecraft:frozen_river");
    }

    static void paintUndergroundBed(WorldGenLevel world, int x, int z, int sea, WaterSurfaces settings,
                                    Map<String, WaterSurfaces.Treatment> beds) {

        var column = UndergroundRiverColumns.find(world, x, z, sea);
        if (column != null) {
            paintUndergroundBed(world, column, settings, beds);
        }
    }

    private static void paintUndergroundBed(WorldGenLevel world, UndergroundRiverColumns.Column column,
                                            WaterSurfaces settings, Map<String, WaterSurfaces.Treatment> beds) {

        if (!replaceable(world.getBlockState(column.bed()))) {
            return;
        }

        String biome = column.biome();
        var treatment = beds.get(biome);
        if (treatment == null) {
            treatment = treatment(world, settings, biome, true);
            beds.put(biome, treatment);
        }

        paintColumn(world, column.bed(), treatment, "bed", 1, !settings.bedOverrides().containsKey(biome));
    }

    private static Column column(WorldGenLevel world, int x, int z, BiPredicate<Integer, Integer> inland,
                                 boolean forced) {

        boolean naturalInland = inland.test(x, z);
        var probe = new BlockPos(x, 64, z);
        if (!DecorationWorldAccess.safe(world, probe) || (!naturalInland && !forced)) {
            return null;
        }

        // Ocean floor ignores water but not trees. Skip leaves/logs without entering cave openings.
        int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, limit = Math.max(world.getMinY() + 1,
            y - 64);
        for (; y >= limit; y--) {
            var position = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, position.above())) {
                return null;
            }

            var state = world.getBlockState(position);
            if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(
                Blocks.SNOW) || state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE) || state.getFluidState().is(
                FluidTags.WATER)) {
                continue;
            }

            if (!replaceable(state)) {
                return null;
            }

            int water = Integer.MIN_VALUE;
            var above = world.getBlockState(position.above());
            if (above.getFluidState().is(FluidTags.WATER)) {
                int q = y + 1;
                for (; q <= Math.min(y + 64, world.getMaxY() - 2); q++) {
                    var blockState = world.getBlockState(new BlockPos(x, q, z));
                    if (blockState.getFluidState().is(FluidTags.WATER) || blockState.is(Blocks.ICE) || blockState.is(
                        Blocks.FROSTED_ICE)) {
                        water = q;
                        continue;
                    }

                    if (!blockState.isAir()) {
                        return null;
                    }

                    break;
                }

                if (q > y + 64) {
                    return null;
                }
            }
            else if (!above.isAir() && !above.is(Blocks.SNOW)) {
                return null;
            }

            String biome = world.getBiome(
                new BlockPos(x, water == Integer.MIN_VALUE ? y + 1 : water + 1, z)).unwrapKey().map(
                k -> k.identifier().toString()).orElse("");
            return new Column(y, water, biome, naturalInland);
        }

        return null;
    }

    public static boolean replaceable(BlockState blockState) {

        return DecorationGround.soil(blockState) || blockState.is(BlockTags.TERRACOTTA) || blockState.is(
            Blocks.SNOW_BLOCK) || blockState.is(Blocks.STONE) || blockState.is(Blocks.ANDESITE) || blockState.is(
            Blocks.DIORITE) || blockState.is(Blocks.GRANITE) || blockState.is(Blocks.TUFF) || blockState.is(
            Blocks.SAND) || blockState.is(Blocks.RED_SAND) || blockState.is(Blocks.SANDSTONE) || blockState.is(
            Blocks.RED_SANDSTONE) || blockState.is(Blocks.GRAVEL) || blockState.is(Blocks.CLAY) || blockState.is(
            Blocks.MUD);
    }

    public static String material(long seed, WaterSurfaces.Treatment t, String kind, int x, int z) {

        long salt = GenerationSeed.derive(seed, "water/" + kind, 0, 0);
        double broad = OpenSimplex2S.noise2(salt, x / t.scale(), z / t.scale());
        double detail = t.detailStrength() == 0 ? 0 : t.detailStrength() * OpenSimplex2S.noise2(salt ^ 0x52495645524cL,
            x / t.detailScale(), z / t.detailScale());
        double n = (broad + detail + 1) * .5;
        int total = t.weights().stream().mapToInt(v -> v).sum();
        double target = Math.clamp(n, 0, .999999) * total;
        for (int i = 0; i < t.materials().size(); i++) {
            target -= t.weights().get(i);
            if (target < 0) {
                return t.materials().get(i);
            }
        }

        return t.materials().get(0);
    }

    /**
     * Independent masks avoid the concentric material bands produced by one shared noise ramp.
     * Highest-weight material is the background. Remaining palette entries are progressively
     * smaller deposits. Weights control prevalence, not exact area percentages.
     */
    private static String bedMaterial(long seed, WaterSurfaces.Treatment t, int x, int z) {

        int base = 0, total = 0;
        for (int i = 0; i < t.weights().size(); i++) {
            int weight = t.weights().get(i);
            total += weight;
            if (weight > t.weights().get(base)) {
                base = i;
            }
        }

        String selected = t.materials().get(base);
        double best = 0;
        int deposit = 0;
        for (int i = 0; i < t.materials().size(); i++) {
            if (i == base || t.weights().get(i) == 0) {
                continue;
            }

            double size = t.scale() / (1 + .45 * deposit++);
            long salt = GenerationSeed.derive(seed, "water/bed/deposit/" + t.materials().get(i), 0, 0);

            // Smaller variation breaks outlines without turning the whole bed into speckles.
            double broad = OpenSimplex2S.noise2(salt, x / size, z / size);
            double fineScale = Math.max(2, Math.min(t.detailScale(), size * .28));
            double detail = t.detailStrength() == 0 ? 0 : OpenSimplex2S.noise2(salt ^ 0x52495645524cL, x / fineScale,
                z / fineScale) * t.detailStrength() * .28;
            double share = (double) t.weights().get(i) / total;
            double score = broad + detail - (.55 - 1.8 * share);
            if (score > best) {
                best = score;
                selected = t.materials().get(i);
            }
        }

        return selected;
    }

    private static boolean paintColumn(WorldGenLevel world, BlockPos position, WaterSurfaces.Treatment t, String kind,
                                       double fade) {

        return paintColumn(world, position, t, kind, fade, false);
    }

    private static boolean paintColumn(WorldGenLevel world, BlockPos position, WaterSurfaces.Treatment t, String kind,
                                       double fade, boolean independentBed) {

        if (!t.enabled()) {
            return false;
        }

        double coverage = t.coverage() * fade;
        double coverageScale = kind.equals("bank") && t.bankShape().continuous() ? t.bankShape().scale() : t.scale();
        double n = (OpenSimplex2S.noise2(GenerationSeed.derive(world.getSeed(), "water/coverage/" + kind, 0, 0),
            position.getX() / coverageScale, position.getZ() / coverageScale) + 1) * .5;
        if (coverage <= 0 || (coverage < 1 && n >= coverage)) {
            return false;
        }

        var id = Identifier.parse(
            independentBed ? bedMaterial(world.getSeed(), t, position.getX(), position.getZ()) : material(
                world.getSeed(), t, kind, position.getX(), position.getZ()));

        // Removed optional mods must never resolve to the registry fallback (air).
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            return false;
        }

        var state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();

        // Bottom-up placement supports gravity blocks and preserves ores, cavities and structures.
        int depth = 0;
        for (; depth < t.depth(); depth++) {
            var neighborPosition = position.below(depth);
            if (!DecorationWorldAccess.safe(world, neighborPosition.below()) || !replaceable(
                world.getBlockState(neighborPosition))) {
                break;
            }
        }

        boolean changed = false;
        for (int d = depth - 1; d >= 0; d--) {
            var q = position.below(d);
            if (state.getBlock() instanceof FallingBlock && !world.getBlockState(q.below()).isSolidRender()) {
                continue;
            }

            world.setBlock(q, state, 2);
            if (d == 0) {
                changed = true;
            }
        }

        return changed;
    }
}
