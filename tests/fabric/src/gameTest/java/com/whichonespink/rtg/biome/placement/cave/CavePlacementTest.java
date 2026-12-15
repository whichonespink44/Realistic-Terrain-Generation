package com.whichonespink.rtg.biome.placement.cave;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Checks regional cave variants and their host eligibility.
 *
 * <p>Baseline and competing catalogues exercise unchanged choices, climate-dependent alternatives
 * and regional keys. Same-column fixtures verify which context values refresh and which remain
 * cached. Fixed-seed results are checked without carving cave blocks.</p>
 */
public final class CavePlacementTest {

    public static void run(Climate.Sampler first, Climate.Sampler second) throws Exception {

        var baseline = new CavePlacement(PlacementDefinitions.baseline());
        var placement = new CavePlacement(definitions());
        var probe = new Unsampled();
        var unseeded = new Climate.Sampler(probe, probe, probe, probe, probe, probe, List.of());
        var digest = MessageDigest.getInstance("SHA-256");
        var choices = new HashSet<String>();
        for (String biome : new String[] { "lush_caves", "dripstone_caves", "deep_dark", "plains" }) {
            var original = new BiomeChoice(biome, "V", "input");
            boolean host = biome.equals("lush_caves") || biome.equals("dripstone_caves");
            check(!baseline.eligible(original), "Single-candidate cave catalogues need no regional selection");
            check(placement.eligible(original) == host, "Only competing lush and dripstone hosts qualify");
            if (!host) {
                continue;
            }

            for (var sampler : new Climate.Sampler[] { first, second, unseeded, first }) {
                for (int x = -32769; x <= 32769; x += 1021) {
                    int z = -x / 3;
                    var dry = new TerrainSignals(-.5, 0, -.7, -.5, 0);
                    var wet = new TerrainSignals(.5, 0, .7, .8, 0);
                    check(baseline.apply(sampler, x, z, dry, original) == original,
                        "Unchanged cave choices retain their original object");
                    check(placement.apply(sampler, x, z, dry, original) == original,
                        "Ineligible alternatives retain the original object");
                    var context = context(placement);
                    long region = context.regionKey();
                    check(region == RegionalChoice.key(seed(sampler), x, z, dry.t(), dry.h()),
                        "New columns use the sampler seed and incoming climate");
                    var result = placement.apply(sampler, x, z, wet, original);
                    check(context(placement) == context && context.regionKey() == region,
                        "Same-column queries retain their context and regional key");
                    check(context.value(PlacementContext.Signal.HUMIDITY) == wet.h()
                            && context.value(PlacementContext.Signal.CONTINENTALITY) == wet.c(),
                        "Same-column queries refresh both eligibility signals");
                    check(result.family().equals(original.family()), "Variants retain the incoming family");
                    if (result != original) {
                        check(result.reason().equals("Regional covered cave variant"), "Variant reason is retained");
                    }

                    choices.add(result.biome());
                    digest.update((region + ":" + result + ":" + (result == original) + "\n")
                        .getBytes(StandardCharsets.UTF_8));
                    placement.apply(sampler, x, z + 1, wet, original);
                    check(context.regionKey() == RegionalChoice.key(seed(sampler), x, z + 1, wet.t(), wet.h()),
                        "Changing only Z refreshes the region");
                    placement.apply(sampler, x, z, wet, original);
                    check(context.regionKey() == RegionalChoice.key(seed(sampler), x, z, wet.t(), wet.h()),
                        "Returning to an earlier column recomputes with its current climate");
                    var nextSampler = sampler == first ? second : first;
                    placement.apply(nextSampler, x, z, dry, original);
                    check(context.regionKey() == RegionalChoice.key(seed(nextSampler), x, z, dry.t(), dry.h()),
                        "Changing sampler at the same coordinates refreshes the region");
                }
            }
        }

        check(choices.containsAll(Set.of("lush_caves", "dripstone_caves", "plains", "forest")),
            "Fixtures exercise original hosts and both alternative catalogues");
        check(HexFormat.of().formatHex(digest.digest()).equals(
                "9328248f5ecad0c10c462dc4f7d06d48a3ddb716d9781c68b5820e6c281dd5ff"),
            "Exact cave regions, variant choices and retained identity across samplers");
        var context = context(placement);
        for (var signal : PlacementContext.Signal.values()) {
            if (signal == PlacementContext.Signal.HUMIDITY || signal == PlacementContext.Signal.CONTINENTALITY) {
                continue;
            }

            try {
                context.value(signal);
                throw new AssertionError("Unsupported cave signal must fail: " + signal);
            }
            catch (IllegalArgumentException expected) {
                check(expected.getMessage().equals("Unavailable cave signal: " + signal), "Signal failure message");
            }
        }

        Object[] worker = new Object[1];
        var thread = new Thread(new Runnable() {
            @Override
            public void run() {

                try {
                    worker[0] = context(placement);
                }
                catch (Exception failure) {
                    worker[0] = failure;
                }
            }
        });
        thread.start();
        thread.join();
        check(worker[0] instanceof PlacementContext && worker[0] != context, "Selection contexts are thread-local");
    }

    private static long seed(Climate.Sampler sampler) {

        if (sampler.weirdness() instanceof Unsampled) {
            return 0;
        }

        var routing = RiverRouting.requireSeeded(sampler.weirdness(), "Missing cave placement seed");
        return routing.woodlands().species().seed();
    }

    private static PlacementContext context(CavePlacement placement) throws Exception {

        var field = CavePlacement.class.getDeclaredField("contexts");
        field.setAccessible(true);
        return (PlacementContext) ((ThreadLocal<?>) field.get(placement)).get();
    }

    private static PlacementDefinitions definitions() {

        var documents = PlacementDefinitions.baseline().documents();
        for (String host : new String[] { "lush", "dripstone" }) {
            var group = documents.get(new DefinitionKey("rtg:placement", "rtg:cave_" + host + "_hosts"))
                .getAsJsonArray("groups").get(0).getAsJsonObject();
            var alternatives = JsonParser.parseString("""
                [{"biome":"minecraft:plains","family":"V","weight":2,"when":[
                  {"signal":"humidity","operator":"ge","value":0.45},
                  {"signal":"continentality","operator":"ge","value":0.0}]}]
                """).getAsJsonArray();
            if (host.equals("dripstone")) {
                alternatives.get(0).getAsJsonObject().addProperty("biome", "minecraft:forest");
            }

            group.add("alternatives", alternatives);
        }

        return PlacementDefinitions.compile(new View(documents));
    }

    private record View(Map<DefinitionKey, JsonObject> documents) implements DefinitionView {

        public Set<DefinitionKey> keys() {

            return documents.keySet();
        }

        public JsonObject document(DefinitionKey key) {

            return documents.get(key).deepCopy();
        }
    }

    private record Unsampled() implements DensityFunction.SimpleFunction {

        public double compute(FunctionContext context) {

            throw new AssertionError("Cave variants must not sample terrain or climate noise");
        }

        public double minValue() {

            return -1;
        }

        public double maxValue() {

            return 1;
        }

        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test probe is not serializable");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
