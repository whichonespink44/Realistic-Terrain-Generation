package com.whichonespink.rtg.surface.water;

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
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Selects ocean-floor materials during the native surface walk for warm, lukewarm, temperate and cold palettes.
 * Its JSON helper scopes those palettes to vanilla ocean biomes and retains the original rule as a fallback.
 *
 * <p>Each applied rule snapshots current-chunk ocean-floor heights and caches the latest column's material.
 * Seeded surface noise selects sediment, with broader patterns in deep oceans.
 * Painting is limited to the upper three levels beneath water below sea level. Dry columns fall through,
 * and unsupported falling materials are replaced with solid support materials.
 */
public record OceanSurfaceRule(String family, boolean deep, int seaLevel, OceanFloorMaterials.Palette palette)
    implements SurfaceRules.RuleSource {

    public OceanSurfaceRule(String family, boolean deep, int seaLevel) {

        this(family, deep, seaLevel, OceanFloorMaterials.Palette.defaults());
    }

    public static final MapCodec<OceanSurfaceRule> CODEC = RecordCodecBuilder.mapCodec(OceanSurfaceRule::fields);

    private static App<RecordCodecBuilder.Mu<OceanSurfaceRule>, OceanSurfaceRule> fields(
        RecordCodecBuilder.Instance<OceanSurfaceRule> instance) {

        return instance.group(
            Codec.STRING.fieldOf("family").forGetter(OceanSurfaceRule::family),
            Codec.BOOL.optionalFieldOf("deep", false).forGetter(OceanSurfaceRule::deep),
            Codec.INT.optionalFieldOf("sea_level", 63).forGetter(OceanSurfaceRule::seaLevel),
            OceanFloorMaterials.Palette.CODEC.optionalFieldOf("palette", OceanFloorMaterials.Palette.defaults())
                .forGetter(OceanSurfaceRule::palette)
        ).apply(instance, OceanSurfaceRule::new);
    }

    public OceanSurfaceRule {

        if (!java.util.Set.of("warm", "lukewarm", "temperate", "cold").contains(family)) {
            throw new IllegalArgumentException("Unknown ocean palette: " + family);
        }
    }

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("ocean_surface"), CODEC);
    }

    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        var chunk = access.rtg$chunk();
        var materials = palette.resolve();
        return new SurfaceRules.SurfaceRule() {
            private int[] heights;
            private int lastX, lastZ, top;
            private boolean ready, wet;
            private int selected;

            public BlockState tryApply(int x, int y, int z) {

                if (heights == null) {
                    heights = new int[256];
                    for (int zz = 0; zz < 16; zz++) {
                        for (int xx = 0; xx < 16; xx++) {
                            heights[zz * 16 + xx] = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, xx, zz);
                        }
                    }
                }

                if (!ready || x != lastX || z != lastZ) {
                    ready = true;
                    lastX = x;
                    lastZ = z;
                    int lx = x & 15, lz = z & 15;
                    top = heights[lz * 16 + lx];
                    wet = top < seaLevel && chunk.getBlockState(new BlockPos(x, top + 1, z)).getFluidState().is(FluidTags.WATER);
                    if (wet) {
                        // Native SURFACE noise already has a broad wavelength. The offset decorrelates detail.
                        double detail = noise.getValue(x * 4.0, 83, z * 4.0);
                        double scale = deep ? .4 : .75;
                        double sediment = noise.getValue(x * scale, 0, z * scale) + .16 * detail;
                        selected = select(family, sediment, detail);
                    }
                }

                // Only the upper three solid levels. Do not surface caves or paint dry ocean-biome boundaries.
                if (!wet || y > top || y < top - 2) {
                    return null;
                }

                BlockState material = materials[selected][y == top ? 0 : 1];
                if (material.getBlock() instanceof FallingBlock
                    && !chunk.getBlockState(new BlockPos(x, y - 1, z)).isSolidRender()) {
                    return materials[selected][2];
                }

                return material;
            }
        };
    }

    public static int select(String family, double sediment, double detail) {

        if (family.equals("warm")) {
            return 0;
        }

        if (family.equals("lukewarm")) {
            return sediment > .25 ? 1 : 0;
        }

        if (family.equals("cold")) {
            return sediment < -.55 ? 0 : 1;
        }

        if (sediment < -.18) {
            return 0;
        }

        if (sediment > .42 && detail > .1) {
            return 2;
        }

        return 1;
    }

    public static JsonElement apply(JsonElement original, int sea) {

        return apply(original, sea, OceanFloorMaterials.defaults());
    }

    public static JsonElement apply(JsonElement original, int sea, OceanFloorMaterials materials) {

        var rules = new JsonArray();
        for (String id : java.util.List.of("ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean", "frozen_ocean", "deep_frozen_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "warm_ocean")) {
            var biome = new JsonObject();
            biome.addProperty("type", "minecraft:biome");
            var ids = new JsonArray();
            ids.add("minecraft:" + id);
            biome.add("biome_is", ids);
            var rule = new JsonObject();
            rule.addProperty("type", "rtg:ocean_surface");
            String family;
            if (id.equals("warm_ocean")) {
                family = "warm";
            }
            else if (id.contains("lukewarm")) {
                family = "lukewarm";
            }
            else if (id.contains("cold") || id.contains("frozen")) {
                family = "cold";
            }
            else {
                family = "temperate";
            }

            rule.addProperty("family", family);
            if (!materials.palette(family).equals(OceanFloorMaterials.Palette.defaults())) {
                rule.add("palette", OceanFloorMaterials.JSON.toJsonTree(materials.palette(family)));
            }

            rule.addProperty("deep", id.startsWith("deep_"));
            rule.addProperty("sea_level", sea);
            var condition = new JsonObject();
            condition.addProperty("type", "minecraft:condition");
            condition.add("if_true", biome);
            condition.add("then_run", rule);
            rules.add(condition);
        }

        rules.add(original);
        var sequence = new JsonObject();
        sequence.addProperty("type", "minecraft:sequence");
        sequence.add("sequence", rules);
        return sequence;
    }
}
