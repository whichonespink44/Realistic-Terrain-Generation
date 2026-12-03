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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;
import com.whichonespink.rtg.terrain.CoastalCliffs;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Covers steep dry cliff columns during the native surface walk, leaving gentle tops and submerged
 * floors to their existing palettes. Candidates must connect downhill to a verified marine shoreline.
 * Each application owns its height snapshot and last-column result, without reading neighbour chunks.
 * The dedicated style field is sampled only for selected non-badlands columns. Painting follows the
 * uninterrupted surface stone column so cave floors below an air gap keep their existing treatment.
 */
public record CoastalCliffSurfaceRule(int seaLevel, double oceanAt, double landAt, double maximumHeight,
                                      CoastalCliffPalettes palettes)
    implements SurfaceRules.RuleSource {

    public CoastalCliffSurfaceRule(int seaLevel, double oceanAt, double landAt, double maximumHeight) {

        this(seaLevel, oceanAt, landAt, maximumHeight, CoastalCliffPalettes.defaults());
    }

    public static final MapCodec<CoastalCliffSurfaceRule> CODEC =
        RecordCodecBuilder.mapCodec(CoastalCliffSurfaceRule::fields);

    private static App<RecordCodecBuilder.Mu<CoastalCliffSurfaceRule>, CoastalCliffSurfaceRule> fields(
        RecordCodecBuilder.Instance<CoastalCliffSurfaceRule> instance) {

        return instance.group(Codec.INT.fieldOf("sea_level").forGetter(CoastalCliffSurfaceRule::seaLevel),
                Codec.DOUBLE.fieldOf("ocean_at").forGetter(CoastalCliffSurfaceRule::oceanAt),
                Codec.DOUBLE.fieldOf("land_at").forGetter(CoastalCliffSurfaceRule::landAt),
                Codec.doubleRange(0, 64).optionalFieldOf("maximum_height", GenerationSettings.CliffHeights.DEFAULT_MAXIMUM)
                    .forGetter(CoastalCliffSurfaceRule::maximumHeight),
                CoastalCliffPalettes.CODEC.optionalFieldOf("palettes", CoastalCliffPalettes.defaults())
                    .forGetter(CoastalCliffSurfaceRule::palettes))
            .apply(instance, CoastalCliffSurfaceRule::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_RULE, Rtg.id("coastal_cliff_surface"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var chunk = access.rtg$chunk();
        var connection = CoastalCliffConnection.CURRENT.get();
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        var styles = access.rtg$random().getOrCreateNoise(CoastalCliffStyle.NOISE);
        return new SurfaceRules.SurfaceRule() {

            private int[] heights;
            private int lastX, lastZ, top;
            private boolean ready, cliff;
            private CoastalCliffStyle.Family family;
            private double weather, selection;
            private boolean transition;
            private CoastalCliffStyle.PatchColumn patches;
            private BlockState[][] materials;
            private double slope;
            private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();

            @Override
            public BlockState tryApply(int x, int y, int z) {

                if (y < seaLevel || y > seaLevel + maximumHeight + 2) {
                    return null;
                }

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
                    top = heights[(z & 15) * 16 + (x & 15)];
                    var sampler = access.rtg$random().sampler();
                    cliff = top >= seaLevel && top <= seaLevel + maximumHeight + 2;
                    if (cliff) {
                        cliff = !CoastalCliffStyle.preservesBiome(access.rtg$biome());
                    }

                    if (cliff) {
                        cliff = CoastalCliffs.surfaceCandidate(TerrainSignals.sample(sampler, x, z), oceanAt, landAt);
                    }

                    if (cliff) {

                        // Shared height queries keep the face decision independent of chunk boundaries.
                        double dx = TerrainQueryCache.height(sampler, x + 4, z)
                            - TerrainQueryCache.height(sampler, x - 4, z);
                        double dz = TerrainQueryCache.height(sampler, x, z + 4)
                            - TerrainQueryCache.height(sampler, x, z - 4);
                        slope = Math.hypot(dx, dz) / 8;
                        cliff = slope >= .85;
                    }

                    if (cliff) {
                        cliff = connection != null && connection.connected(x, z);
                    }

                    if (cliff) {
                        if (materials == null) {
                            materials = palettes.resolve();
                        }

                        boolean frozen = access.rtg$biome().value().coldEnoughToSnow(position.set(x, top, z), seaLevel);
                        selection = styles.getValue(x, 0, z);
                        weather = noise.getValue(x * .22, 71, z * .22);
                        family = CoastalCliffStyle.family(selection, frozen);
                        transition = !frozen && CoastalCliffStyle.transition(selection);
                    }
                }

                if (!cliff || y > top || access.rtg$stoneDepthAbove() != top - y + 1) {
                    return null;
                }

                // Gentle shoulders keep their biome's soil and grass or snow cap.
                if (slope < 1.25 && y >= top - 1) {
                    return null;
                }

                var selected = family;
                if (transition) {
                    if (patches == null) {
                        patches = new CoastalCliffStyle.PatchColumn();
                    }

                    selected = CoastalCliffStyle.family(selection, false, patches.sample(noise, x, y, z));
                }

                return CoastalCliffStyle.material(materials, selected, y, top, weather);
            }
        };
    }

    public static JsonElement prepend(JsonElement original, int seaLevel, GenerationSettings.CoastSettings coast) {

        var rule = new JsonObject();
        rule.addProperty("type", "rtg:coastal_cliff_surface");
        rule.addProperty("sea_level", seaLevel);
        rule.addProperty("ocean_at", coast.oceanAt());
        rule.addProperty("land_at", coast.landAt());
        rule.addProperty("maximum_height", coast.cliffs().maximum());
        rule.add("palettes", CoastalCliffPalettes.JSON.toJsonTree(coast.palettes()));
        var rules = new JsonArray();
        rules.add(rule);
        rules.add(original);
        var sequence = new JsonObject();
        sequence.addProperty("type", "minecraft:sequence");
        sequence.add("sequence", rules);
        return sequence;
    }
}
