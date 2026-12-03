package com.whichonespink.rtg.diagnostics;

import com.google.gson.JsonObject;

import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;
import com.whichonespink.rtg.terrain.TerrainSignals;

import static com.whichonespink.rtg.diagnostics.ScreenshotDiagnostics.GSON;

/**
 * Builds predicted terrain reports for selected horizontal positions on the diagnostics worker.
 *
 * <p>TerrainSampler supplies base heights, biome choices and density signals without generating chunks.
 * The report includes surface-treatment eligibility, biome-rule inputs and vertical density samples, with
 * extra profile details when the relevant RTG mode is active.
 *
 * <p>These are generator predictions, not observations of finished terrain. Carvers, surface painting,
 * decorations and structures can make the actual world differ from the sampled base surface.
 */
final class ScreenshotTerrainSamples {

    static JsonObject point(TerrainSampler sampler, int x, int z, String role, GenerationSettings tuning) {

        var point = new JsonObject();
        int y = sampler.height(x, z);
        point.addProperty("role", role);
        point.addProperty("x", x);
        point.addProperty("z", z);
        point.addProperty("base_surface_top_face_y", y);
        point.addProperty("predicted_surface_biome", sampler.biome(x, y, z));
        var ruleAt = new DensityFunction.SinglePointContext((x >> 2) << 2, 128, (z >> 2) << 2);
        var climate = sampler.random().sampler();
        if (sampler.generator().getBiomeSource() instanceof com.whichonespink.rtg.surface.biome.SurfaceGeography geography) {
            String natural = geography.naturalSurfaceBiome(x, z, climate);
            point.addProperty("water_surface_natural_biome", natural);
            point.addProperty("water_surface_geography_eligible", com.whichonespink.rtg.surface.water.WaterSurfacePainter.nonMarine(natural));
            String visible = sampler.biome(x, 128, z);
            var water = tuning.surface().ground().water();
            point.addProperty("water_bed_geography_eligible", com.whichonespink.rtg.surface.water.WaterSurfacePainter.geographyEligible(com.whichonespink.rtg.surface.water.WaterSurfacePainter.nonMarine(natural), geography.forcedSurfaceBiome(), water, visible, true));
            point.addProperty("water_bank_geography_eligible", com.whichonespink.rtg.surface.water.WaterSurfacePainter.geographyEligible(com.whichonespink.rtg.surface.water.WaterSurfacePainter.nonMarine(natural), geography.forcedSurfaceBiome(), water, visible, false));
            point.addProperty("water_surface_note", "Natural geography and per-treatment eligibility reported separately. Explicit Paint bypasses marine exclusion only in single-biome worlds; substrate, coverage and protection checks still apply.");
        }

        var rule = new JsonObject();
        rule.addProperty("quart_block_x", ruleAt.blockX());
        rule.addProperty("quart_block_z", ruleAt.blockZ());
        rule.addProperty("temperature", climate.temperature().compute(ruleAt));
        rule.addProperty("continentalness", climate.continentalness().compute(ruleAt));
        rule.addProperty("erosion", climate.erosion().compute(ruleAt));
        rule.addProperty("nominal_height", 128 + 128 * climate.depth().compute(ruleAt));
        point.add("biome_rule_inputs", rule);
        var signals = sampler.signals(x, y, z);
        point.add("surface_signals", GSON.toJsonTree(signals));
        if (signals.containsKey("dune_raw_normalized")) {
            var dune = new JsonObject();
            double raw = com.whichonespink.rtg.terrain.noise.DuneDensity.rawHeight(signals.get("dune_raw_normalized"), tuning.simplex().shape(SimplexTuning.Family.ARID).relief());
            dune.addProperty("raw_dune_height", raw);
            dune.addProperty("final_nominal_height", signals.get("final_nominal_height"));
            dune.addProperty("nominal_spacing_blocks", signals.get("dune_nominal_spacing_blocks"));
            dune.addProperty("note", "Raw dune height precedes mesa/province, valley, coast and elevation blending; its difference from final height is NOT solely valley lowering. Native block height also includes density interpolation/detail.");
            point.add("dune_diagnostics", dune);
        }

        if (sampler.generator().getBiomeSource() instanceof RtgBiomeSource full && full.complete()) {
            var input = TerrainSignals.sample(climate, ruleAt.blockX(), ruleAt.blockZ());
            var choice = full.choice(climate, ruleAt.blockX(), y, ruleAt.blockZ());
            point.addProperty("arid_region_experiment", full.aridRegions());
            point.addProperty("arid_province_weight", TerrainMasks.aridProvince(input));
            point.addProperty("arid_mesa_weight", TerrainMasks.aridMesa(input));
            point.add("profile_weights", GSON.toJsonTree(TerrainMasks.masks(input)));
            point.addProperty("profile_weights_kind", "Independent influence masks, not normalized weights");
            point.addProperty("dominant_profile", choice.familyName());
            point.addProperty("selected_terrain_family", choice.family());
            point.addProperty("selection_reason", choice.reason());
            var vertical = new JsonObject();
            for (int by : new int[]{-48, 0, 64, 128, 240, 300}) {
                vertical.addProperty(Integer.toString(by), sampler.biome(x, by, z));
            }

            point.add("vertical_biomes", vertical);
        }
        else if (sampler.generator().getBiomeSource() instanceof RtgBiomeSource biomeSource && biomeSource.active()) {
            var weights = ProfileSignals.weights(signals.get("continentalness"), signals.get("erosion"), tuning.coast());
            point.add("profile_weights", GSON.toJsonTree(weights));
            point.addProperty("dominant_profile", weights.dominant());
        }

        var density = new JsonObject();
        for (int h : new int[]{32, 64, 96, 128, 160, 192, 224, 256, 288}) {
            density.addProperty(Integer.toString(h), sampler.random().router().finalDensity().compute(new DensityFunction.SinglePointContext(x, h, z)));
        }

        point.add("final_density_by_y", density);
        return point;
    }
}
