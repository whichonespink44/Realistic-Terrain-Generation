package com.whichonespink.rtg.generation;

import com.whichonespink.rtg.generation.noise.SmoothBinaryOperation;

import com.whichonespink.rtg.generation.noise.SmoothUnaryOperation;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.noise.ExactHorizontalCache;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.surface.condition.BroadShadowCondition;
import com.whichonespink.rtg.surface.condition.BroadSlopeCondition;
import com.whichonespink.rtg.surface.condition.LocalSlopeCondition;
import com.whichonespink.rtg.surface.condition.ShadingNoiseCondition;
import com.whichonespink.rtg.surface.rock.RockSurfaceRule;
import com.whichonespink.rtg.surface.rule.BadlandsSurfaceRule;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.surface.water.CoastalCliffSurfaceRule;
import com.whichonespink.rtg.surface.water.OceanSurfaceRule;
import com.whichonespink.rtg.terrain.noise.BankApproachDensity;
import com.whichonespink.rtg.terrain.noise.CellularRiverDensity;
import com.whichonespink.rtg.terrain.noise.CoastalCliffDensity;
import com.whichonespink.rtg.terrain.noise.DuneDensity;
import com.whichonespink.rtg.terrain.noise.OpenSimplexDensity;
import com.whichonespink.rtg.terrain.noise.ProtectedCaveDensity;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;
import com.whichonespink.rtg.terrain.noise.RiverSectionDensity;
import com.whichonespink.rtg.terrain.noise.ValleyRiverDensity;

/**
 * Registers RTG's density-function types, surface conditions, material rules and biome-source codec.
 * The mod initializer calls this before worldgen resources need those registered types.
 *
 * <p>It also installs the world-load setup callback. The biome-source registration keeps its saved
 * workbench_profiles ID even though the codec serves RTG worlds beyond the editor.
 */
public final class GenerationRuntime {

    public static void register() {

        ValleyRiverDensity.register();
        RiverSectionDensity.register();
        RiverPassageDensity.register();
        BankApproachDensity.register();
        CoastalCliffDensity.register();
        RiverRouting.register();
        ProtectedCaveDensity.register();
        CellularRiverDensity.register();
        LocalSlopeCondition.register();
        OceanSurfaceRule.register();
        CoastalCliffSurfaceRule.register();
        BadlandsSurfaceRule.register();
        BiomeSurfaceRule.register();
        RockSurfaceRule.register();
        ShadingNoiseCondition.register();
        BroadSlopeCondition.register();
        BroadShadowCondition.register();
        OpenSimplexDensity.register();
        DuneDensity.register();
        ExactHorizontalCache.register();
        SmoothBinaryOperation.register();
        SmoothUnaryOperation.register();
        WorldGenerationSetup.register();
        Registry.register(BuiltInRegistries.BIOME_SOURCE, Rtg.id("workbench_profiles"), RtgBiomeSource.CODEC);
    }
}
