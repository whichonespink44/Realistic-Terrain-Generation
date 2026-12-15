package com.whichonespink.rtg.surface.rule;

import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceSettings;
import com.whichonespink.rtg.surface.condition.LocalSlopeCondition;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Paints red sediment on gentle badlands ground and continuous terracotta beds through steeper mesa faces.
 * Positions below the configured sea level fall through to the remaining surface rules.
 *
 * <p>The applied rule snapshots ocean-floor heights on first use and retains its latest column calculation.
 * Local slope and surface noise select the sediment cover, while broad noise offsets the repeating beds.
 * The JSON helper prepends separate rules for the three vanilla badlands biomes, preserving the original
 * rule as their fallback.
 */
public record BadlandsSurfaceRule(int seaLevel, double slopeThreshold, BadlandsStrata strata)
    implements SurfaceRules.RuleSource {

    public static final double DEFAULT_SLOPE = .65;
    public static final MapCodec<BadlandsSurfaceRule> CODEC = RecordCodecBuilder.mapCodec(BadlandsSurfaceRule::fields);
    private static final BadlandsStrata DEFAULT_STRATA = BadlandsStrata.defaults();

    /**
     * Resolves blocks after registration, when Forge has initialized block-state caches.
     */
    private static final class DefaultMaterials {

        private static final BadlandsStrata.Resolved VALUE = DEFAULT_STRATA.resolve();
    }

    public BadlandsSurfaceRule(int seaLevel, double slopeThreshold) {

        this(seaLevel, slopeThreshold, DEFAULT_STRATA);
    }

    private static App<RecordCodecBuilder.Mu<BadlandsSurfaceRule>, BadlandsSurfaceRule> fields(
        RecordCodecBuilder.Instance<BadlandsSurfaceRule> instance) {

        return instance.group(
            Codec.INT.optionalFieldOf("sea_level", 63).forGetter(BadlandsSurfaceRule::seaLevel),
            Codec.doubleRange(0, 3).optionalFieldOf("slope_threshold", DEFAULT_SLOPE)
                .forGetter(BadlandsSurfaceRule::slopeThreshold),
            BadlandsStrata.CODEC.optionalFieldOf("strata", BadlandsStrata.defaults()).forGetter(
                BadlandsSurfaceRule::strata)
        ).apply(instance, BadlandsSurfaceRule::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("badlands_surface"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var chunk = access.rtg$chunk();
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        var materials = strata.equals(DEFAULT_STRATA) ? DefaultMaterials.VALUE : strata.resolve();
        var beds = materials.beds();
        return new SurfaceRules.SurfaceRule() {

            private int[] heights;
            private int lastX;
            private int lastZ;
            private int top;
            private int offset;
            private boolean ready;
            private boolean covered;
            private boolean sandstone;

            @Override
            public BlockState tryApply(int x, int y, int z) {

                if (y < seaLevel) {
                    return null;
                }

                if (heights == null) {
                    heights = new int[256];
                    for (int dz = 0; dz < 16; dz++) {
                        for (int dx = 0; dx < 16; dx++) {
                            heights[dz * 16 + dx] = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, dx, dz);
                        }
                    }
                }

                if (!ready || lastX != x || lastZ != z) {
                    ready = true;
                    lastX = x;
                    lastZ = z;
                    top = heights[(z & 15) * 16 + (x & 15)];
                    double slope = LocalSlopeCondition.slope(heights, x & 15, z & 15);
                    double edge = noise.getValue(x * 3.0, 419, z * 3.0);
                    double mix = noise.getValue(x * 2.0, 127, z * 2.0);
                    covered = slope < slopeThreshold + .12 * edge;
                    sandstone = mix + .15 * edge > .24;

                    // Shared broad displacement keeps a bed aligned across opposing walls.
                    offset = (int) Math.round(3 * noise.getValue(x * .22, 0, z * .22));
                }

                if (covered && y >= top - 2) {
                    if (y < top || sandstone || !chunk.getBlockState(new BlockPos(x, y - 1, z)).isSolidRender()) {
                        return materials.filler();
                    }

                    return materials.top();
                }

                // Colour the solid mesa above sea level, including the lower faces of tall cliffs.
                return beds[Math.floorMod(y + offset, beds.length)];
            }
        };
    }

    private static JsonElement authoredBase(String biome, int sea,
                                            SurfaceBook.Base base) {

        var stone = new JsonObject();
        stone.addProperty("type", "minecraft:block");
        var state = new JsonObject();
        state.addProperty("Name", "minecraft:stone");
        stone.add("result_state", state);
        var normal = BaseSurfaceRules.apply(stone, Map.of(biome, base), sea);
        var condition = new JsonObject();
        condition.addProperty("type", "minecraft:biome");
        var biomes = new JsonArray();
        biomes.add(biome);
        condition.add("biome_is", biomes);
        var range = new JsonObject();
        range.addProperty("type", "minecraft:y_above");
        var anchor = new JsonObject();
        anchor.addProperty("absolute", sea);
        range.add("anchor", anchor);
        range.addProperty("surface_depth_multiplier", 0);
        range.addProperty("add_stone_depth", false);
        var bounded = new JsonObject();
        bounded.addProperty("type", "minecraft:condition");
        bounded.add("if_true", range);
        bounded.add("then_run", normal);
        var scoped = new JsonObject();
        scoped.addProperty("type", "minecraft:condition");
        scoped.add("if_true", condition);
        scoped.add("then_run", bounded);
        return scoped;
    }

    public static JsonElement apply(JsonElement original, int sea, SurfaceSettings tuning) {

        JsonArray rules = new JsonArray();
        for (String biome : new String[]{"minecraft:badlands", "minecraft:eroded_badlands",
            "minecraft:wooded_badlands"}) {
            if (tuning.ground().features().containsKey(biome)) {
                rules.add(authoredBase(biome, sea, tuning.ground().base(biome)));
                continue;
            }

            JsonArray biomes = new JsonArray();
            biomes.add(biome);
            JsonObject condition = new JsonObject();
            condition.addProperty("type", "minecraft:biome");
            condition.add("biome_is", biomes);
            JsonObject rule = new JsonObject();
            rule.addProperty("type", "rtg:badlands_surface");
            rule.addProperty("sea_level", sea);
            rule.addProperty("slope_threshold", tuning.badlandsSlope(biome));
            if (!tuning.badlandsMaterials().equals(DEFAULT_STRATA)) {
                rule.add("strata", BadlandsStrata.JSON.toJsonTree(tuning.badlandsMaterials()));
            }

            JsonObject scoped = new JsonObject();
            scoped.addProperty("type", "minecraft:condition");
            scoped.add("if_true", condition);
            scoped.add("then_run", rule);
            rules.add(scoped);
        }

        rules.add(original);
        JsonObject sequence = new JsonObject();
        sequence.addProperty("type", "minecraft:sequence");
        sequence.add("sequence", rules);
        return sequence;
    }
}
