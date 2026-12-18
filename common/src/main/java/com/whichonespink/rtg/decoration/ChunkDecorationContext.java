package com.whichonespink.rtg.decoration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverage;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverColumns;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverFaces;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.decoration.region.RegionalPlacement;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter.BankSite;

/**
 * Holds mutable state for one chunk's decoration pass on its generation worker.
 *
 * <p>DecorationGeneratorMixin installs this context around native decoration and restores any enclosing
 * context afterwards. It holds the resolved recipe book, deposit policies and prepared bank sites, along
 * with shared underground river columns, the current stage, placed-feature identity and active brush.
 *
 * <p>DecorationEngine uses the phase flags to run each group once. Feature and brush callers must restore
 * or clear their temporary state when they finish, including on failure. This context isn't shared between
 * generation threads.
 */
public final class ChunkDecorationContext {

    public static final ThreadLocal<ChunkDecorationContext> CURRENT = new ThreadLocal<>();

    public final Map<String, OreDeposits.Policy> depositLimits;
    public final RecipeBook book;
    public final RegionalBook regions;
    public final GenerationPolicies generationPolicies;
    public final WorldGenLevel level;
    public final BlockPos origin;
    public final List<SnowCoverage.Request> snowCoverage = new ArrayList<>();
    public final Map<Long, List<BoundingBox>> powderSnowStructures = new HashMap<>();
    public StructureManager structures;
    public Brush brush;
    public RegionalPlacement regionalPlacement;
    public BiomeManager nativeBiomes;
    public UndergroundRiverColumns riverColumns;
    public List<UndergroundRiverFaces.Face> riverFaces;
    public List<BlockPos> riverFooting;
    public Map<Long, BankSite> banks = Map.of();
    public boolean decorated;
    public boolean decoratedAfter;
    public List<BankSite> sites = List.of();
    public int stage = -1;
    public String feature;

    public ChunkDecorationContext(RecipeBook recipes, WorldGenLevel world, BlockPos position) {

        this(recipes, world, position, WorldGenerationPolicies.get(world));
    }

    public ChunkDecorationContext(RecipeBook recipes, WorldGenLevel world, BlockPos position,
                                  GenerationPolicies policies) {

        this(recipes, world, position, policies, RegionalBook.empty());
    }

    public ChunkDecorationContext(RecipeBook recipes, WorldGenLevel world, BlockPos position,
                                  GenerationPolicies policies, RegionalBook regions) {

        this.regions = regions;
        generationPolicies = policies;
        book = recipes;
        level = world;
        origin = position;
        depositLimits = OreDeposits.index(recipes);
    }
}
