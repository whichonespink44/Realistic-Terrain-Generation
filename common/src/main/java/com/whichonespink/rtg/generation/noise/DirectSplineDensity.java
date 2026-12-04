package com.whichonespink.rtg.generation.noise;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;

import com.google.common.collect.ImmutableList;

import net.minecraft.util.BoundedFloatFunction;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Samples native splines with density functions bound directly to their coordinates.
 *
 * <p>DensityGraphMapper uses a Preparation while mapping a graph. It shares adapted spline nodes by
 * identity within that preparation, retaining native float sampling and interpolation. Unknown spline
 * implementations keep the original density wrapper.
 *
 * <p>Adapted splines share immutable knot and derivative data, not mutable sample caches. This is a
 * runtime adapter and has no codec.
 */
public final class DirectSplineDensity implements DensityFunction {

    private final CubicSpline<Coordinate> spline;

    private record Coordinate(DensityFunction function) implements BoundedFloatFunction<FunctionContext> {

        @Override
        public float apply(FunctionContext context) {

            return (float) function.compute(context);
        }

        @Override
        public float minValue() {

            return (float) function.minValue();
        }

        @Override
        public float maxValue() {

            return (float) function.maxValue();
        }
    }

    private DirectSplineDensity(CubicSpline<Coordinate> spline) {

        this.spline = spline;
    }

    /**
     * Shared only within a single graph mapping. Mapped coordinates remain chunk-local.
     */
    static final class Preparation {

        private final IdentityHashMap<CubicSpline<DensityFunctions.Spline.Coordinate>, CubicSpline<Coordinate>> mapped;

        Preparation(int entries) {

            mapped = new IdentityHashMap<>(entries);
        }

        int size() {

            return mapped.size();
        }

        DensityFunction adapt(DensityFunctions.Spline source) {

            var adapted = DirectSplineDensity.adapt(source.spline(), mapped);

            // Preserve third-party spline sampling when its representation is unfamiliar.
            if (adapted == null) {
                return source;
            }

            return new DirectSplineDensity(adapted);
        }
    }

    private static CubicSpline<Coordinate> adapt(CubicSpline<DensityFunctions.Spline.Coordinate> source,
                                                 IdentityHashMap<CubicSpline<DensityFunctions.Spline.Coordinate>, CubicSpline<Coordinate>> mapped) {

        // Constants are already final and don't need an identity-map entry.
        if (source instanceof CubicSpline.Constant<DensityFunctions.Spline.Coordinate> constant) {
            return reuseConstant(constant);
        }

        var found = mapped.get(source);
        if (found != null) {
            return found;
        }

        CubicSpline<Coordinate> result;
        if (source instanceof CubicSpline.Multipoint<DensityFunctions.Spline.Coordinate> multi) {
            var values = reusableConstantValues(multi.values());
            if (values == null) {
                values = adaptValues(multi.values(), mapped);
                if (values == null) {
                    return null;
                }
            }

            // Native mapCoordinates also reuses the immutable knot/derivative arrays.
            result = new CubicSpline.Multipoint<>(new Coordinate(multi.coordinate().function()),
                multi.locations(), values, multi.derivatives(), multi.minValue(), multi.maxValue());
        }
        else {
            return null;
        }

        mapped.put(source, result);
        return result;
    }

    private static List<CubicSpline<Coordinate>> adaptValues(
        List<CubicSpline<DensityFunctions.Spline.Coordinate>> values,
        IdentityHashMap<CubicSpline<DensityFunctions.Spline.Coordinate>, CubicSpline<Coordinate>> mapped) {

        var builder = ImmutableList.<CubicSpline<Coordinate>>builderWithExpectedSize(values.size());
        if (values instanceof RandomAccess) {
            for (int i = 0; i < values.size(); i++) {
                var child = adapt(values.get(i), mapped);
                if (child == null) {
                    return null;
                }

                builder.add(child);
            }
        }
        else {
            for (var value : values) {
                var child = adapt(value, mapped);
                if (child == null) {
                    return null;
                }

                builder.add(child);
            }
        }

        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private static List<CubicSpline<Coordinate>> reusableConstantValues(
        List<CubicSpline<DensityFunctions.Spline.Coordinate>> values) {

        if (!(values instanceof ImmutableList<?>)) {
            return null;
        }

        for (int i = 0; i < values.size(); i++) {
            if (!(values.get(i) instanceof CubicSpline.Constant<?>)) {
                return null;
            }
        }

        // Constants ignore the context. Copying also detaches partial views from larger backing lists.
        return (List<CubicSpline<Coordinate>>) (List<?>) ImmutableList.copyOf(values);
    }

    @SuppressWarnings("unchecked")
    private static CubicSpline<Coordinate> reuseConstant(CubicSpline.Constant<?> constant) {

        // A constant has no coordinate or context-dependent state.
        return (CubicSpline<Coordinate>) (CubicSpline<?>) constant;
    }

    @Override
    public double compute(FunctionContext context) {

        return CubicSpline.sample(spline, context);
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        provider.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new DirectSplineDensity(spline.mapCoordinates(c -> new Coordinate(visitor.apply(c.function()))));
    }

    @Override
    public double minValue() {

        return spline.minValue();
    }

    @Override
    public double maxValue() {

        return spline.maxValue();
    }

    @Override
    public boolean equals(Object o) {

        if (o == null || getClass() != o.getClass()) return false;
        DirectSplineDensity that = (DirectSplineDensity) o;
        return Objects.equals(spline, that.spline);
    }

    @Override
    public int hashCode() {

        return Objects.hashCode(spline);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        throw new UnsupportedOperationException("NoiseChunk runtime spline is not serializable");
    }
}
