package com.whichonespink.rtg.surface.condition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Tests scaled vanilla surface noise against a cutoff for material shading.
 * Larger scale values spread the horizontal pattern over a wider area.
 *
 * <p>The noise comes from the current random state. Each applied condition caches its last X/Z answer,
 * since the sample uses a fixed Y and doesn't vary down the column.
 */
public record ShadingNoiseCondition(double cutoff, double scale) implements SurfaceRules.ConditionSource {

    public static final MapCodec<ShadingNoiseCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.DOUBLE.fieldOf("cutoff").forGetter(ShadingNoiseCondition::cutoff),
        Codec.doubleRange(.25, 4).fieldOf("scale").forGetter(ShadingNoiseCondition::scale)
    ).apply(i, ShadingNoiseCondition::new));

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Rtg.id("shading_noise"), CODEC);
    }

    public MapCodec<? extends SurfaceRules.ConditionSource> codec() {

        return CODEC;
    }

    public SurfaceRules.Condition apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var noise = access.rtg$random().getOrCreateNoise(Noises.SURFACE);
        return new SurfaceRules.Condition() {
            private int x, z;
            private boolean ready, value;

            public boolean test() {

                if (!ready || x != access.rtg$x() || z != access.rtg$z()) {
                    x = access.rtg$x();
                    z = access.rtg$z();
                    ready = true;
                    value = noise.getValue(x / scale, 0, z / scale) >= cutoff;
                }

                return value;
            }
        };
    }
}
