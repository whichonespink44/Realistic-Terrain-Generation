package com.whichonespink.rtg.terrain.noise;

import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Defines a bounded river passage independently of the mountain surface above it.
 * A narrow open-river core widens with the same mountain influence that preserves the valley roof.
 * This is a regional cover estimate, not a measurement of finished roof thickness.
 * Broad horizontal variation sets the roof and width. Bounded 3D detail shapes only the upper boundary. The water variant supplies a shallow
 * footprint with a small edge allowance, used only to fill existing air below the waterline.
 */
public record RiverPassageDensity(DensityFunction river, DensityFunction land, DensityFunction mountain,
                                  DensityFunction variation, int seaLevel, boolean waterOnly, long seed)
    implements DensityFunction {

    public RiverPassageDensity(DensityFunction river, DensityFunction land, DensityFunction mountain, int seaLevel) {

        this(river, land, mountain, DensityFunctions.zero(), seaLevel, false);
    }

    public RiverPassageDensity(DensityFunction river, DensityFunction land, DensityFunction mountain,
                               DensityFunction variation, int seaLevel, boolean waterOnly) {

        this(river, land, mountain, variation, seaLevel, waterOnly, 0);
    }

    public RiverPassageDensity seeded(long worldSeed) {

        return new RiverPassageDensity(river, land, mountain, variation, seaLevel, waterOnly, worldSeed);
    }

    public static final int MAXIMUM_CLEARANCE = 18;
    private static final double PASSAGE_COVER_END = .65;

    public static final double COVER_START = .05;
    public static final double COVER_END = .35;

    public static final MapCodec<RiverPassageDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(RiverPassageDensity::fields);

    private static App<RecordCodecBuilder.Mu<RiverPassageDensity>, RiverPassageDensity> fields(
        RecordCodecBuilder.Instance<RiverPassageDensity> instance) {

        return instance.group(
            DensityFunction.CODEC.fieldOf("river").forGetter(RiverPassageDensity::river),
            DensityFunction.CODEC.fieldOf("land").forGetter(RiverPassageDensity::land),
            DensityFunction.CODEC.optionalFieldOf("mountain", DensityFunctions.constant(1))
                .forGetter(RiverPassageDensity::mountain),
            DensityFunction.CODEC.optionalFieldOf("variation", DensityFunctions.zero())
                .forGetter(RiverPassageDensity::variation),
            Codec.INT.fieldOf("sea_level").forGetter(RiverPassageDensity::seaLevel),
            Codec.BOOL.optionalFieldOf("water_only", false).forGetter(RiverPassageDensity::waterOnly)
        ).apply(instance, RiverPassageDensity::new);
    }

    public static boolean enabled() {

        return !Boolean.getBoolean("rtg.disableRiverTunnels");
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("river_passage"), MAP_CODEC);
    }

    public static double shape(double river, double land, double mountain, int y, int sea) {

        return shape(river, land, mountain, 0, y, sea, false);
    }

    public static double shape(double river, double land, double mountain, double variation, int y, int sea,
                               boolean waterOnly) {

        double density = rawShape(river, land, mountain, variation, y, sea, waterOnly, 0, 0);
        return density < 0 ? density : 1;
    }

    public static double shapedDensity(double river, double land, double mountain, double variation, int y, int sea,
                                       boolean waterOnly, double wallNoise) {

        double density = rawShape(river, land, mountain, variation, y, sea, waterOnly, wallNoise, wallNoise);
        return density < 0 ? density : 1;
    }

    private static double rawShape(double river, double land, double mountain, double variation, int y, int sea,
                                   boolean waterOnly, double wallNoise, double roofNoise) {

        if ((!waterOnly && (y <= sea - 8 || y >= sea + MAXIMUM_CLEARANCE)) || land <= 0) {
            return 1;
        }

        double cover = Math.clamp((mountain - COVER_START) / (PASSAGE_COVER_END - COVER_START), 0, 1);
        cover = cover * cover * (3 - 2 * cover);
        double detail = Math.clamp(variation, -1, 1);

        // Mouths widen more gradually than the open valley closes above them.
        double width = .03 + (.11 + .02 * detail) * cover;
        double vertical = 0;
        if (waterOnly) {

            // A shallow collar fills native air at the carved edge without cutting more rock.
            width += .008;
        }
        else if (y < sea) {
            vertical = (y - sea) / 8.0;
        }
        else {
            double clearance = 12 + (3 + 3 * detail) * cover;
            vertical = (y - sea) / clearance;
        }

        double horizontal = Math.abs(river) / width;
        double verticalSquared = vertical * vertical;
        double density = horizontal * horizontal + verticalSquared - 1;
        if (!waterOnly && y > sea + 2) {
            double fade = Math.clamp((y - sea - 2) / 6.0, 0, 1);
            fade = fade * fade * (3 - 2 * fade) * cover;

            // Steeper lower walls roll into shoulders instead of shrinking as nested ellipses.
            density += fade * (verticalSquared * verticalSquared - verticalSquared);
            double centre = Math.clamp((Math.abs(river) - .01) / .02, 0, 1);
            double headroom = Math.clamp((y - sea - 10) / 3.0, 0, 1);
            double protection = Math.max(centre, headroom);
            protection = protection * protection * (3 - 2 * protection);
            double roofLimit = Math.clamp((sea + MAXIMUM_CLEARANCE - y) / 4.0, 0, 1);

            // Separate fields keep wall recesses from dictating the ceiling shape.
            double walls = .35 * Math.clamp(wallNoise, -1, 1);
            double roof = .22 * Math.clamp(roofNoise, -1, 1) * Math.clamp(verticalSquared, 0, 1);
            density += (walls + roof) * fade * protection * roofLimit;
        }

        return Math.max(-1, Math.max(density, 1 - 2 * land));
    }

    @Override
    public double compute(FunctionContext context) {

        int y = context.blockY();
        if (!waterOnly && (y <= seaLevel - 8 || y >= seaLevel + MAXIMUM_CLEARANCE)) {
            return 1;
        }

        double distance = river.compute(context);
        if (Math.abs(distance) >= (waterOnly ? .168 : .21)) {
            return 1;
        }

        double landValue = land.compute(context);
        if (landValue <= .5) {
            return 1;
        }

        double mountainValue = mountain.compute(context);
        double detail = 0;
        if (mountainValue > COVER_START) {
            detail = variation.compute(context);
        }

        double density = rawShape(distance, landValue, mountainValue, detail, y, seaLevel, waterOnly, 0, 0);

        // Only the upper boundary needs 3D detail. Deep interior, water and distant rock skip the sample.
        if (!waterOnly && y > seaLevel + 2 && mountainValue > COVER_START
            && Math.abs(density) < .58 && !(Math.abs(distance) <= .01 && y <= seaLevel + 10)) {
            double walls = OpenSimplex2S.noise3_ImproveXZ(seed ^ 0x52495657414c4cL,
                context.blockX() / 16.0, y / 7.0, context.blockZ() / 16.0);
            double roof = OpenSimplex2S.noise3_ImproveXZ(seed ^ 0x524956524f4f46L,
                context.blockX() / 23.0, y / 11.0, context.blockZ() / 23.0);
            density = rawShape(distance, landValue, mountainValue, detail, y, seaLevel, false, walls, roof);
        }

        return density < 0 ? density : 1;
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        provider.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new RiverPassageDensity(visitor.apply(river), visitor.apply(land), visitor.apply(mountain), visitor.apply(variation), seaLevel, waterOnly, seed);
    }

    @Override
    public double minValue() {

        return -1;
    }

    @Override
    public double maxValue() {

        return 1;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}
