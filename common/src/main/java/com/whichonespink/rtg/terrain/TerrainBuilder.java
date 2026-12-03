package com.whichonespink.rtg.terrain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;

import static com.whichonespink.rtg.terrain.SimplexTuning.Family.ARID;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.COASTS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.ISLANDS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.LOWLANDS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.MOUNTAINS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.OCEANS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.PLATEAUS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.RIVERS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.SHELVES;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.UPLANDS;
import static com.whichonespink.rtg.terrain.SimplexTuning.Family.WETLANDS;
import static com.whichonespink.rtg.terrain.TerrainExpression.abs;
import static com.whichonespink.rtg.terrain.TerrainExpression.add;
import static com.whichonespink.rtg.terrain.TerrainExpression.binaryOperation;
import static com.whichonespink.rtg.terrain.TerrainExpression.blend;
import static com.whichonespink.rtg.terrain.TerrainExpression.constant;
import static com.whichonespink.rtg.terrain.TerrainExpression.inv;
import static com.whichonespink.rtg.terrain.TerrainExpression.mul;
import static com.whichonespink.rtg.terrain.TerrainExpression.ref;
import static com.whichonespink.rtg.terrain.TerrainExpression.smooth;
import static com.whichonespink.rtg.terrain.TerrainMasks.ARID_MESA;
import static com.whichonespink.rtg.terrain.TerrainMasks.ARID_PROVINCE;
import static com.whichonespink.rtg.terrain.TerrainMasks.C;
import static com.whichonespink.rtg.terrain.TerrainMasks.E;
import static com.whichonespink.rtg.terrain.TerrainMasks.H;
import static com.whichonespink.rtg.terrain.TerrainMasks.LAKE;
import static com.whichonespink.rtg.terrain.TerrainMasks.MAJOR_MOUNTAIN;
import static com.whichonespink.rtg.terrain.TerrainMasks.MASKS;
import static com.whichonespink.rtg.terrain.TerrainMasks.MOUNTAIN;
import static com.whichonespink.rtg.terrain.TerrainMasks.R;
import static com.whichonespink.rtg.terrain.TerrainMasks.RIVER_ROOM;
import static com.whichonespink.rtg.terrain.TerrainMasks.T;
import static com.whichonespink.rtg.terrain.TerrainMasks.W;

/**
 * Builds the density-function definitions that shape RTG's complete terrain, from ocean basins and
 * coasts to inland hills, mountains, rivers and lakes.
 *
 * <p>{@link TerrainFunctions} calls this after loading the base functions and installing the custom
 * terrain profiles. It adds and replaces entries in that function map using the supplied generation
 * settings. Minecraft evaluates the resulting functions during generation. This class assembles their
 * JSON definitions rather than placing blocks or choosing biomes.
 *
 * <p>{@link TerrainMasks} supplies the geographic influences shared with biome selection, while
 * {@link TerrainExpression} combines them with the terrain profiles. Keeping those inputs shared lets
 * terrain shape and biome eligibility follow the same geography without reading finished chunks.
 * The input map must already contain the base functions expected by {@link #install}.
 */
public final class TerrainBuilder {

    private static TerrainExpression stored(Map<String, JsonElement> map, String name, TerrainExpression expr) {

        var cache = new JsonObject();
        cache.addProperty("type", "minecraft:cache_2d");
        cache.add("argument", expr.json());
        map.put("complete/" + name, cache);
        return ref("rtg:terrain/complete/" + name);
    }

    /**
     * Broad ownership with small coast-only detail. No biome or finished-chunk feedback.
     */
    public static final double ORGANISED_LAND_GAIN = .08;

    private static void installContinents(Map<String, JsonElement> map, double breadth) {

        for (String part : List.of("landmass", "coast_detail")) {
            var noise = new JsonObject();
            noise.addProperty("type", "rtg:opensimplex2s");
            noise.addProperty("scale", (part.equals("landmass") ? 3072 : 384) * breadth);
            noise.addProperty("octaves", part.equals("landmass") ? 2 : 3);
            noise.addProperty("detail_decay", .2);
            noise.addProperty("salt", part.equals("landmass") ? 0x525447434f4e54L : 0x525447434f4153L);
            var cache = new JsonObject();
            cache.addProperty("type", "minecraft:cache_2d");
            cache.add("argument", noise);
            map.put("complete/" + part, cache);
        }

        TerrainExpression broad = add(constant(.06), mul(constant(.95), ref("rtg:terrain/complete/landmass")));

        // Detail fades away before reaching the established inland and deep-basin cores.
        TerrainExpression edge = inv(smooth(.08, .38, abs(broad)));

        // Authored land/ocean balance: balanced alongside inland river suppression towards 70% dry land.
        // Offset after coastal detail to preserve its shape and the existing spatial scale.
        TerrainExpression combined = add(constant(ORGANISED_LAND_GAIN),
            add(broad, mul(mul(constant(.085), edge), ref("rtg:terrain/complete/coast_detail"))));
        var cache = new JsonObject();
        cache.addProperty("type", "minecraft:flat_cache");
        cache.add("argument", combined.json());
        map.put("overworld/continents", cache);
    }

    public static void install(Map<String, JsonElement> map, GenerationSettings tuning) throws java.io.IOException {

        // Broaden the shared land/ocean field independently of climate regions and rivers.
        // Retain Minecraft's small-scale coordinate warp, as with climate breadth.
        if (tuning.world().organisedLand()) {
            installContinents(map, tuning.world().continentalBreadth());
        }
        else if (tuning.world().continentalBreadth() != 1) {
            var continents = map.get("overworld/continents").deepCopy().getAsJsonObject();
            var noise = continents.getAsJsonObject("argument");
            noise.addProperty("xz_scale", noise.get("xz_scale").getAsDouble() / tuning.world().continentalBreadth());
            map.put("overworld/continents", continents);
        }

        // Offset the shared field, not its frequency. Both router sampling and terrain
        // expressions resolve this resource, so shore geometry and biome eligibility agree.
        if (tuning.world().landBias() != 0) {
            var continents = map.get("overworld/continents").deepCopy().getAsJsonObject();
            var shifted = new JsonObject();
            shifted.addProperty("type", "minecraft:add");
            shifted.add("argument1", continents.get("argument"));
            shifted.addProperty("argument2", tuning.world().landBias());
            continents.add("argument", shifted);
            map.put("overworld/continents", continents);
        }

        var router = TerrainResources.read("noise-settings").getAsJsonObject("noise_router");
        map.put("complete/temperature", router.get("temperature").deepCopy());
        map.put("complete/humidity", router.get("vegetation").deepCopy());
        map.put("complete/region", map.get("experiment/profile_signal").deepCopy());

        // Broaden shared biome/terrain eligibility fields only. Keep profile shapes, coast
        // and river signals untouched. Native small-scale coordinate warp is retained.
        double breadth = tuning.world().climateBreadth();
        if (breadth != 1) {
            for (String key : List.of("complete/temperature", "complete/humidity", "complete/region")) {
                var noise = map.get(key).getAsJsonObject();
                noise.addProperty("xz_scale", noise.get("xz_scale").getAsDouble() / breadth);
            }
        }

        if (tuning.simplex().aridRegions()) {
            map.put("complete/arid_region", map.get("complete/region").deepCopy());
        }

        // Preserve the base upland response, not the overwritten three-profile offset.
        map.put("complete/upland_offset", TerrainResources.read("base/offset"));
        double riverBreadth = tuning.world().riverBreadth();

        // Compact equivalent: shared per-worker primitive cache, not per-graph tables.
        for (boolean shoulder : new boolean[]{false, true}) {
            var field = new JsonObject();
            field.addProperty("type", "rtg:valley_river");
            field.addProperty("spacing", Math.clamp(1200 * riverBreadth, 128, 8192));
            field.addProperty("shoulder", shoulder);
            map.put(shoulder ? "complete/river_shoulder" : "complete/river_signal", field);
        }

        if (RiverPassageDensity.enabled() && tuning.world().undergroundRivers().enabled()) {
            var variation = new JsonObject();
            variation.addProperty("type", "rtg:opensimplex2s");
            variation.addProperty("scale", 192);
            variation.addProperty("octaves", 1);
            variation.addProperty("salt", 0x52495650415353L);
            var cachedVariation = new JsonObject();
            cachedVariation.addProperty("type", "minecraft:cache_2d");
            cachedVariation.add("argument", variation);
            map.put("complete/river_passage_variation", cachedVariation);
            var passage = new JsonObject();
            passage.addProperty("type", "rtg:river_passage");
            passage.addProperty("river", "rtg:terrain/complete/river_signal");
            passage.add("land", smooth(-.08, .04, C).json());
            passage.addProperty("mountain", "rtg:terrain/complete/mountains");
            passage.addProperty("variation", "rtg:terrain/complete/river_passage_variation");
            passage.addProperty("sea_level", 63);
            map.put("complete/river_passage", passage);
            var water = passage.deepCopy();
            water.addProperty("water_only", true);
            map.put("complete/river_passage_water", water);
        }

        // Local shape controls footprint. Separate broad eligibility controls abundance.
        for (boolean region : new boolean[]{false, true}) {
            var noise = new JsonObject();
            noise.addProperty("type", "rtg:opensimplex2s");
            noise.addProperty("scale", region ? 1500 : 420);
            noise.addProperty("octaves", region ? 1 : 2);
            noise.addProperty("detail_decay", .25);
            noise.addProperty("warp", region ? 0 : .18);
            noise.addProperty("salt", region ? 0x4c414b45524547L : 0x4c414b455342L);
            map.put(region ? "complete/lake_region" : "complete/lake_shape", noise);
        }

        // Shared shoreline and bed detail keeps the bank and shallows coherent.
        var lakeDetail = new JsonObject();
        lakeDetail.addProperty("type", "rtg:opensimplex2s");
        lakeDetail.addProperty("scale", 64);
        lakeDetail.addProperty("octaves", 1);
        lakeDetail.addProperty("detail_decay", .25);
        lakeDetail.addProperty("warp", .12);
        lakeDetail.addProperty("salt", 0x4c414b45454447L);
        map.put("complete/lake_detail", lakeDetail);
        TerrainExpression lakeRegion = smooth(-.15, .20, ref("rtg:terrain/complete/lake_region"));
        // Relax regional scarcity inland, retaining the existing river-side lake recipe.
        TerrainExpression secludedOpportunity = mul(constant(.9), smooth(1.2, 2.4, abs(R)));
        lakeRegion = binaryOperation("max", lakeRegion, secludedOpportunity);
        map.put("complete/lake_noise", add(add(ref("rtg:terrain/complete/lake_shape"),
            mul(constant(.14), ref("rtg:terrain/complete/lake_detail"))), mul(constant(-.65), inv(lakeRegion))).json());
        var masks = new HashMap<String, TerrainExpression>();
        for (var entry : MASKS.entrySet()) {
            masks.put(entry.getKey(), stored(map, entry.getKey(), entry.getValue()));
        }

        TerrainExpression low = masks.get("lowlands"), rugged = masks.get("rugged"), mountain = masks.get("mountains");

        // River centres occupy W near zero. Crests grow away from that axis.
        TerrainExpression riverShoulder = smooth(.08, .70, abs(W));

        // Preserve peak relief in the mountain cores where channels are already excluded.
        TerrainExpression ridge = inv(smooth(0, .85, abs(W)));
        var p = tuning.profile();
        var coast = tuning.coast();
        TerrainExpression upland = add(constant(128), mul(constant(128), ref("rtg:terrain/complete/upland_offset")));

        // Broaden approaches using existing families, without changing classification or river masks.
        // Most locations get the wider transition. Uncommon high-|W| areas retain steeper edges.
        TerrainExpression steepApproach = mul(constant(.65), smooth(.50, .80, abs(W)));
        TerrainExpression lowApproach = blend(smooth(-.22, .40, E), low, steepApproach);
        TerrainExpression mountainApproach = blend(inv(smooth(-.65, -.12, E)), mountain, steepApproach);

        // Let existing cores express their mountain shape instead of remaining a diluted
        // upland blend. Keep the outer approach and disabled-shape baseline unchanged.
        TerrainExpression committedCore = smooth(.20, .75, mountain);
        mountainApproach = blend(mountainApproach, binaryOperation("max", mountainApproach, committedCore),
            constant(tuning.simplex().shape(MOUNTAINS).strength()));
        stored(map, "major_mountain", MAJOR_MOUNTAIN);
        TerrainExpression lowland = add(constant(p.plainsHeight()), mul(constant(p.plainsRelief()), W));
        lowland = simplexShape(map, tuning, LOWLANDS, lowland, constant(p.plainsHeight()), false);
        upland = simplexShape(map, tuning, UPLANDS, upland, constant(112), false);
        TerrainExpression inland = blend(upland, lowland, lowApproach);
        inland = blend(inland,
            simplexShape(map, tuning, SimplexTuning.Family.RUGGED, add(constant(112), mul(constant(48), riverShoulder)),
                constant(112), true), rugged);
        inland = blend(inland,
            simplexShape(map, tuning, PLATEAUS, add(constant(126), mul(constant(18), smooth(-.4, .4, W))),
                constant(126), false), masks.get("plateaus"));
        inland = blend(inland,
            simplexShape(map, tuning, ARID, add(constant(77), mul(constant(12), W)), constant(77), false),
            masks.get("arid"));
        inland = blend(inland, simplexShape(map, tuning, MOUNTAINS,
            add(constant(p.mountainHeight() - 20), mul(constant(p.mountainRelief()), ridge)),
            constant(p.mountainHeight() - 20), true), mountainApproach);
        TerrainExpression aridRegion = constant(0);
        if (tuning.simplex().aridRegions()) {
            aridRegion = stored(map, "arid_province", ARID_PROVINCE);
            TerrainExpression mesa = stored(map, "arid_mesa", ARID_MESA);
            var duneShape = tuning.simplex().shape(ARID);
            var mesaShape = tuning.simplex().shape(PLATEAUS);
            var dune = new JsonObject();
            dune.addProperty("type", "rtg:dunes");
            dune.addProperty("scale", duneShape.scale());
            dune.addProperty("octaves", duneShape.octaves());
            map.put("complete/dunes", dune);
            TerrainExpression dunes = add(constant(com.whichonespink.rtg.terrain.noise.DuneDensity.BASE_HEIGHT),
                mul(constant(com.whichonespink.rtg.terrain.noise.DuneDensity.heightMultiplier(duneShape.relief())),
                    ref("rtg:terrain/complete/dunes")));
            TerrainExpression mesas = mesaTerrain(map, tuning, mesaShape.relief());

            // Region ownership and its internal desert/mesa split are shared with biome selection.
            // Override generic mountains in arid interiors. Preserve downstream coasts and rivers.
            inland = blend(inland, blend(dunes, mesas, mesa), aridRegion);
        }

        inland = blend(inland,
            simplexShape(map, tuning, WETLANDS, add(constant(61), mul(constant(2), W)), constant(61), false),
            masks.get("wetlands"));

        // Lower, broader banks dominate. Rugged/plateau shoulders retain some incision.
        // Never raise an already low wetland to the bank target.
        TerrainExpression hardCountry = binaryOperation("max", rugged, masks.get("plateaus"));
        TerrainExpression bankHeight = blend(constant(65), constant(69), hardCountry);
        var riverTuning = tuning.simplex().shape(RIVERS);
        if (riverTuning.strength() > 0) {
            bankHeight = add(bankHeight,
                mul(constant(riverTuning.strength() * riverTuning.relief() * .5), simplexNoise(map, tuning, RIVERS)));
        }

        TerrainExpression bankStrength = blend(constant(.98), constant(.94), hardCountry);
        TerrainExpression valley = masks.get("valleys");
        if (riverTuning.strength() > 0) {

            // Broader, separately varying valleys share the route but not the small
            // shoreline detail. Inner banks use precisely the same field as the channel.
            TerrainExpression filtered = ref("rtg:terrain/complete/river_shoulder");
            TerrainExpression shoulderW = blend(R, filtered, smooth(.13, .35, abs(R)));
            TerrainExpression broadValley = mul(inv(smooth(.08, .65, abs(shoulderW))),
                mul(RIVER_ROOM, mul(smooth(-.08, .04, C), inv(MOUNTAIN))));
            TerrainExpression widerShoulders = blend(broadValley, valley, mul(constant(.25), hardCountry));
            valley = blend(valley, widerShoulders, constant(riverTuning.strength()));
        }

        // Diagnostic snapshots of the exact expressions. These aren't extra runtime evaluations.
        if (tuning.simplex().aridRegions()) {
            map.put("complete/pre_valley_height", inland.json());
            map.put("complete/valley_lowering_weight", mul(bankStrength, valley).json());
        }

        TerrainExpression openRiver = masks.get("rivers");
        if (RiverPassageDensity.enabled() && tuning.world().undergroundRivers().enabled()) {

            // Fade the open valley independently of the passage, without resampling the height graph.
            TerrainExpression open = inv(
                smooth(RiverPassageDensity.COVER_START, RiverPassageDensity.COVER_END, mountain));
            valley = mul(valley, open);
            openRiver = mul(openRiver, open);
        }

        inland = blend(inland, binaryOperation("min", inland, bankHeight), mul(bankStrength, valley));
        inland = blend(inland, simplexShape(map, tuning, RIVERS, constant(56), constant(56), false), openRiver);
        TerrainExpression lake = stored(map, "lake_influence", LAKE);

        // Modest local variation breaks uniform submerged contours without moving the regional lake mask.
        TerrainExpression lakeBed = add(add(constant(56), mul(constant(2), W)),
            mul(constant(2.2), ref("rtg:terrain/complete/lake_detail")));
        inland = blend(inland, binaryOperation("min", inland, lakeBed), lake);
        TerrainExpression sea = blend(
            simplexShape(map, tuning, OCEANS, add(constant(coast.oceanFloor()), mul(constant(5), W)),
                constant(coast.oceanFloor()), false),
            simplexShape(map, tuning, SHELVES, add(constant(coast.shelfHeight()), mul(constant(2), W)),
                constant(coast.shelfHeight()), false), smooth(-.7, coast.oceanAt(), C));
        TerrainExpression land = smooth(coast.oceanAt(), coast.landAt(), C);
        TerrainExpression surface = CoastalCliffs.shape(sea, inland, land, coast.oceanAt(), coast.landAt(),
            63 - tuning.elevation() * 128, coast.cliffs());
        var coastTuning = tuning.simplex().shape(COASTS);
        if (coastTuning.strength() > 0) {
            surface = add(surface,
                mul(mul(constant(4 * coastTuning.strength() * coastTuning.relief()), mul(land, inv(land))),
                    simplexNoise(map, tuning, COASTS)));
        }

        // Swamp and Mangrove lowlands: a wet/dry mosaic around sea level.
        // Geography owns this mask (never query final biomes from their own height).
        // Established river/lake cores keep their existing relief.
        map.put("complete/swamp_influence", constant(0).json());
        var wetlandShape = tuning.simplex().shape(WETLANDS);
        if (wetlandShape.strength() > 0) {
            var hummocks = new JsonObject();
            hummocks.addProperty("type", "rtg:opensimplex2s");
            hummocks.addProperty("scale", Math.clamp(wetlandShape.scale() * .20, 16, 128));
            hummocks.addProperty("octaves", 2);
            hummocks.addProperty("detail_decay", .3);
            hummocks.addProperty("salt", 0x5357414d504cL);
            var cached = new JsonObject();
            cached.addProperty("type", "minecraft:cache_2d");
            cached.add("argument", hummocks);
            map.put("complete/swamp_hummocks", cached);

            // Warmer, wetter mangrove country gets more submerged pockets using
            // existing climate signals. Final biome queries would create a height cycle.
            TerrainExpression mangroveWetness = mul(smooth(.22, .40, T), smooth(.24, .40, H));
            TerrainExpression marshCentre = add(constant(62.95), mul(constant(-.35), mangroveWetness));
            TerrainExpression marsh = stored(map, "swamp_floor", add(marshCentre, mul(constant(wetlandShape.relief()),
                add(mul(constant(.30), simplexNoise(map, tuning, WETLANDS)),
                    mul(constant(1.35), ref("rtg:terrain/complete/swamp_hummocks"))))));
            TerrainExpression room = mul(smooth(.25, .60, masks.get("wetlands")),
                smooth(-.10, .00, C));
            room = mul(room, mul(inv(smooth(.45, .95, masks.get("rivers"))), inv(smooth(.75, 1, lake))));

            // Full ownership in wetland interiors. Blend only at regional margins.
            // Keep strong channel/lake cores, but allow their shoulders to become marsh.
            surface = blend(surface, marsh,
                stored(map, "swamp_influence", mul(constant(wetlandShape.strength()), room)));
        }

        surface = blend(surface,
            simplexShape(map, tuning, ISLANDS, add(constant(78), mul(constant(12), ridge)), constant(78), true),
            masks.get("islands"));
        TerrainExpression height = stored(map, "height", add(surface, constant(tuning.elevation() * 128)));
        map.put("overworld/offset", mul(constant(1.0 / 128), add(height, constant(-128))).json());
        map.put("overworld/factor", constant(6 * tuning.factor()).json());
        map.put("overworld/jaggedness", mul(constant(.12 * tuning.jaggedness()), mountain).json());

        // Very little fine density detail in water/lowlands. More on rugged land. All transitions continuous.
        TerrainExpression detail = mul(land,
            add(constant(.12), add(mul(constant(.25), rugged), mul(constant(.35), mountain))));
        TerrainExpression softBanks = binaryOperation("max", lake,
            binaryOperation("max", masks.get("rivers"), mul(constant(.8), valley)));
        detail = blend(detail, constant(.025), binaryOperation("max", masks.get("wetlands"), softBanks));
        TerrainExpression roughness = add(constant(.025), detail);
        if (tuning.simplex().aridRegions()) {
            roughness = blend(roughness, constant(.025), aridRegion);
        }

        double lowStrength = tuning.simplex().shape(LOWLANDS).strength();
        double uplandStrength = tuning.simplex().shape(UPLANDS).strength();
        if (lowStrength > 0 || uplandStrength > 0) {

            // Isolate fine density detail only where the enabled gentle profiles contribute.
            // The same continuous exclusions preserve rugged, mountain and other profile cores.
            TerrainExpression gentle = mul(land, blend(constant(uplandStrength), constant(lowStrength), lowApproach));
            for (TerrainExpression excluded : List.of(rugged, masks.get("plateaus"), masks.get("arid"),
                mountainApproach, masks.get("wetlands"), masks.get("rivers"), masks.get("islands"))) {
                gentle = mul(gentle, inv(excluded));
            }

            map.put("complete/roughness_before_smoothing", roughness.json());
            TerrainExpression suppression = stored(map, "gentle_detail_suppression", gentle);
            roughness = mul(roughness, inv(suppression));
        }

        map.put("base/roughness", roughness.json());

        // Memoize horizontal height and roughness when OpenSimplex shaping is enabled.
        // These two expressions are X/Z-only. Never move this wrapper around final density or caves.
        if (tuning.simplex().enabledCount() > 0 || tuning.simplex().aridRegions()) {
            for (String name : List.of("complete/height", "base/roughness")) {
                var cache = new JsonObject();
                cache.addProperty("type", "rtg:exact_horizontal_cache");
                cache.add("argument", map.get(name));
                map.put(name, cache);
            }
        }

        // Remove air-side asymmetry around the surface BEFORE native 8-block interpolation.
        // Positive (solid) density is unchanged. Far above terrain, fade back to the old
        // air response between 32 and 64 blocks above nominal height. Caves stay intact.
        var slope = map.get("base/sloped_cheese").deepCopy().getAsJsonObject();
        var product = slope.getAsJsonObject("argument1");
        var quarter = product.getAsJsonObject("argument2");
        map.put("complete/original_slope_response", quarter.deepCopy());
        map.put("complete/linear_slope_response", quarter.get("argument").deepCopy());
        product.add("argument2", blend(ref("rtg:terrain/complete/original_slope_response"),
            ref("rtg:terrain/complete/linear_slope_response"),
            smooth(-.5, -.25, ref("rtg:terrain/base/depth"))).json());
        map.put("base/sloped_cheese", slope);
        for (String name : List.of("base/caves/entrances", "base/caves/noodle")) {
            var protectedDensity = new JsonObject();
            protectedDensity.addProperty("type", "minecraft:add");
            protectedDensity.add("argument1", map.get(name));
            protectedDensity.add("argument2",
                mul(constant(.35), ref("rtg:terrain/base/caves/surface_protection")).json());
            map.put(name, protectedDensity);
        }
    }

    /**
     * Stable independent salts let one profile be tuned without reshuffling the others.
     */
    private static TerrainExpression simplexNoise(Map<String, JsonElement> map, GenerationSettings tuning,
                                                  SimplexTuning.Family family) {

        var shape = tuning.simplex().shape(family);
        String name = "complete/opensimplex_" + family.id();
        if (!map.containsKey(name)) {
            var noise = new JsonObject();
            noise.addProperty("type", "rtg:opensimplex2s");
            noise.addProperty("scale", shape.scale());
            noise.addProperty("octaves", shape.octaves());
            noise.addProperty("salt", family.salt);
            if (family == LOWLANDS || family == UPLANDS) {

                // Retain the calmer octave balance without bending coordinates.
                noise.addProperty("warp", 0);
                noise.addProperty("detail_decay", .3);
            }

            // Lift lowland depressions without shifting the noise or changing positive hills.
            if (family == LOWLANDS) {
                noise.addProperty("hollow_compression", 1.5);
            }

            var cache = new JsonObject();
            cache.addProperty("type", "minecraft:cache_2d");
            cache.add("argument", noise);
            map.put(name, cache);
        }

        return ref("rtg:terrain/" + name);
    }

    private static TerrainExpression simplexShape(Map<String, JsonElement> map, GenerationSettings tuning,
                                                  SimplexTuning.Family family, TerrainExpression baseline,
                                                  TerrainExpression centre, boolean ridged) {

        var shape = tuning.simplex().shape(family);
        if (shape.strength() == 0) {

            // Preserve the exact baseline recipe, including its original bounds.
            return baseline;
        }

        TerrainExpression noise = simplexNoise(map, tuning, family);
        if (ridged) {

            // No saturated interval at the crest: only the noise zero-crossing reaches full relief.
            // Squaring lowers shoulders and separates crests without chopping off their tops.
            TerrainExpression crest = inv(abs(noise));
            noise = mul(crest, crest);
            if (family == SimplexTuning.Family.RUGGED) {
                noise = ruggedProfile(map, noise, simplexNoise(map, tuning, family));
            }

            if (family == MOUNTAINS) {

                // Separate broad crests into summits and saddles without clipping a ceiling.
                // Keep the original ridge axis and fade the change with the mountain blend.
                String summitName = "complete/mountain_summits";
                var summit = new JsonObject();
                summit.addProperty("type", "rtg:opensimplex2s");
                summit.addProperty("scale", Math.clamp(shape.scale() * .65, 16, 16384));
                summit.addProperty("octaves", 2);
                summit.addProperty("detail_decay", .25);
                summit.addProperty("salt", 0x53554d4d4954L);
                var cached = new JsonObject();
                cached.addProperty("type", "minecraft:cache_2d");
                cached.add("argument", summit);
                map.put(summitName, cached);
                TerrainExpression prominence = smooth(-.45, .45, ref("rtg:terrain/" + summitName));
                noise = mul(mul(noise, crest), add(constant(.65), mul(constant(.75), prominence)));
            }
        }

        if (family == PLATEAUS) {
            noise = smooth(-.35, .35, noise);
        }

        TerrainExpression target = add(centre, mul(constant(shape.relief()), noise));
        if (family == MOUNTAINS) {

            // More vertical separation, not a lifted platform: lower saddles slightly
            // while increasing crest relief within the same broad mountain cores.
            TerrainExpression core = ref("rtg:terrain/complete/major_mountain");
            target = add(add(centre, mul(constant(-12), core)),
                mul(mul(constant(shape.relief()), add(constant(1), mul(constant(.25), core))), noise));
        }

        if (family == RIVERS) {
            target = new TerrainExpression("bounded", 0, "60", target, null);
        }

        if (family == SHELVES || family == OCEANS) {
            target = new TerrainExpression("bounded", -48, "61", target, null);
        }

        return blend(baseline, target, constant(shape.strength()));
    }

    private static TerrainExpression mesaTerrain(Map<String, JsonElement> map, GenerationSettings tuning,
                                                 double relief) {

        TerrainExpression plateau = simplexNoise(map, tuning, PLATEAUS);

        // The plateau field leaves open basins even away from rivers. Along a river,
        // both walls follow its broad corridor, with locally varying setbacks.
        TerrainExpression upland = add(plateau, constant(.16));
        TerrainExpression setback = add(constant(-.58), add(mul(constant(.30), plateau), mul(constant(.16), W)));
        TerrainExpression corridor = add(mul(constant(1.05), ref("rtg:terrain/complete/river_shoulder")), setback);
        TerrainExpression cut = binaryOperation("min", upland, corridor);
        TerrainExpression position = stored(map, "mesa_position", blend(cut, upland, MOUNTAIN));

        // Low saddles can drain along a cross-cutting wash. Fade it out at the main river.
        TerrainExpression flank = simplexNoise(map, tuning, UPLANDS);
        TerrainExpression wash = add(constant(-.46), add(mul(constant(3.5), abs(flank)), mul(constant(.85), plateau)));
        TerrainExpression dry = smooth(.45, 1.25, ref("rtg:terrain/complete/river_shoulder"));
        TerrainExpression opening = stored(map, "mesa_opening",
            blend(position, binaryOperation("min", position, wash), dry));

        // Retain a substantial bench on both flanks while varying its width and rise.
        TerrainExpression shelfRoom = smooth(-.35, .35, flank);
        TerrainExpression bench = smooth(-.27, -.15, opening);
        TerrainExpression upperPosition = add(opening, add(mul(constant(.55), W), mul(constant(-.16), flank)));
        TerrainExpression rim = smooth(.03, .16, upperPosition);
        TerrainExpression midRise = add(constant(1.18), mul(constant(.64), shelfRoom));
        TerrainExpression tiers = add(mul(midRise, bench), mul(add(constant(4.30), mul(constant(-1), midRise)), rim));
        TerrainExpression floor = add(constant(78), mul(constant(5), plateau));
        return stored(map, "mesa_height", add(floor, mul(constant(relief), tiers)));
    }

    private static TerrainExpression ruggedProfile(Map<String, JsonElement> map, TerrainExpression ridge,
                                                   TerrainExpression relief) {

        TerrainExpression original = stored(map, "rugged_ridge", ridge);
        TerrainExpression middle = add(constant(.40), mul(constant(.19), smooth(-.5, .5, H)));
        var spline = new JsonObject();
        spline.add("coordinate", add(original, mul(constant(-1), middle)).json());
        var points = new JsonArray();

        // A shallow grade through the middle, with smooth joins to the original hillside.
        addShoulderPoint(points, -.36, 0, 0);
        addShoulderPoint(points, -.14, .13, -.93);
        addShoulderPoint(points, .14, -.13, -.93);
        addShoulderPoint(points, .36, 0, 0);
        spline.add("points", points);
        var correction = new JsonObject();
        correction.addProperty("type", "minecraft:spline");
        correction.add("spline", spline);
        map.put("complete/rugged_shoulder_delta", correction);

        // Keep the legacy ridge definitions available to existing definition references.
        TerrainExpression upland = W;
        if (map.containsKey("complete/opensimplex_uplands")) {
            upland = ref("rtg:terrain/complete/opensimplex_uplands");
        }

        // Signed relief gives hills different sides instead of enclosing every noise lobe with a crest.
        TerrainExpression position = add(mul(constant(.75), relief), mul(constant(.25), upland));
        TerrainExpression upperPosition = add(position, mul(constant(.22), upland));
        TerrainExpression ramps = smooth(-.25, .25, add(upland, mul(constant(.35), W)));
        TerrainExpression lowerRise = blend(smooth(-.23, -.12, position), smooth(-.38, .03, position), ramps);
        TerrainExpression upperRise = blend(smooth(.16, .27, upperPosition),
            smooth(.01, .42, upperPosition), inv(ramps));

        // Sloping shoulders separate short faces; offset transitions avoid fixed-height terraces.
        TerrainExpression ground = add(constant(.28),
            add(mul(constant(.16), upland), mul(constant(.12), relief)));
        TerrainExpression profile = add(ground,
            add(mul(constant(.40), lowerRise), mul(constant(.35), upperRise)));
        return stored(map, "rugged_profile", profile);
    }

    private static void addShoulderPoint(JsonArray points, double location, double value, double derivative) {

        var point = new JsonObject();
        point.addProperty("location", location);
        point.addProperty("value", value);
        point.addProperty("derivative", derivative);
        points.add(point);
    }

    private TerrainBuilder() {

    }
}
