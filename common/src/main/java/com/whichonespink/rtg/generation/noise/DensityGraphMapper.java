package com.whichonespink.rtg.generation.noise;

import java.util.IdentityHashMap;
import java.util.RandomAccess;

import com.google.common.collect.ImmutableList;

import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;

/**
 * Maps a density graph once while preserving shared nodes by source identity.
 *
 * <p>Children are mapped before the delegate sees their parent, matching native traversal order.
 * Spline nodes have a separate identity map. Chunk preparation can then install horizontal caches and
 * runtime arithmetic or spline adapters, subject to their diagnostic switches.
 *
 * <p>The prepared-output shortcut is only valid within the same NoiseChunk wrapping operation.
 * Borrowed mapping tables belong to this operation until close returns their cleared storage. Failed
 * operations discard their tables. Standalone constructors don't borrow storage or require closing.
 * DensityPreparationSizing records their sizes without retaining the mapped graphs.
 */
public final class DensityGraphMapper implements DensityFunction.Visitor, AutoCloseable {

    private final DensityFunction.Visitor delegate;
    private IdentityHashMap<DensityFunction, DensityFunction> mapped;
    private DensityMappingTables tables;
    private final boolean chunkColumns;
    private final boolean preparedOutputs;
    private final boolean directSplines;
    private final boolean constantChains;
    private final boolean scratchAddition;
    private IdentityHashMap<CubicSpline<DensityFunctions.Spline.Coordinate>,
        CubicSpline<DensityFunctions.Spline.Coordinate>> mappedSplines;
    private static final Class<?> COMPILED = compiledDensity();
    private final DirectSplineDensity.Preparation splinePreparation;

    private static Class<?> compiledDensity() {

        try {
            return Class.forName("com.ishland.c2me.opts.dfc.common.gen.jvm.CompiledDensityFunction");
        }
        catch (ClassNotFoundException exception) {
            return null;
        }
    }

    public DensityGraphMapper(DensityFunction.Visitor delegate, boolean chunkColumns, boolean preparedOutputs) {

        this(delegate, chunkColumns, preparedOutputs, 32, 32, 32);
    }

    public DensityGraphMapper(DensityFunction.Visitor delegate, boolean chunkColumns, boolean preparedOutputs,
                              int expectedEntries, int splineEntries, int adaptedSplineEntries) {

        this(delegate, chunkColumns, preparedOutputs, expectedEntries, splineEntries, adaptedSplineEntries, null);
    }

    private DensityGraphMapper(DensityFunction.Visitor delegate, boolean chunkColumns, boolean preparedOutputs,
                               int expectedEntries, int splineEntries, int adaptedSplineEntries,
                               DensityMappingTables tables) {

        this.tables = tables;
        if (tables == null) {
            this.mapped = new IdentityHashMap<>(expectedEntries);
            this.mappedSplines = new IdentityHashMap<>(splineEntries);
        }
        else {
            this.mapped = tables.mapped;
            this.mappedSplines = tables.splines;
        }
        this.splinePreparation = new DirectSplineDensity.Preparation(adaptedSplineEntries);
        this.scratchAddition = chunkColumns && !Boolean.getBoolean("rtg.disableDensityScratchReuse");
        this.delegate = delegate;
        this.chunkColumns = chunkColumns;
        this.preparedOutputs = preparedOutputs;
        this.constantChains = chunkColumns && !Boolean.getBoolean("rtg.disableConstantChains");
        this.directSplines = chunkColumns && !Boolean.getBoolean("rtg.disableDirectSplines");
    }

    public static DensityGraphMapper forChunk(DensityFunction.Visitor delegate, boolean chunkColumns,
                                              boolean preparedOutputs, DensityPreparationSizing sizes) {

        DensityMappingTables tables = null;
        if (preparedOutputs && !Boolean.getBoolean("rtg.disableDensityTableReuse")) {
            tables = DensityMappingTables.forChunk(sizes.mapped(), sizes.splines());
        }

        return new DensityGraphMapper(delegate, chunkColumns, preparedOutputs, sizes.mapped(), sizes.splines(),
            sizes.adaptedSplines(), tables);
    }

    public static DensityGraphMapper forClimate(DensityFunction.Visitor delegate, boolean chunkColumns,
                                                DensityPreparationSizing sizes) {

        DensityMappingTables tables = null;
        if (!Boolean.getBoolean("rtg.disableDensityTableReuse")) {
            tables = DensityMappingTables.forClimate(sizes.mapped(), sizes.splines());
        }

        return new DensityGraphMapper(delegate, chunkColumns, true, sizes.mapped(), sizes.splines(),
            sizes.adaptedSplines(), tables);
    }

    /**
     * Returns borrowed storage after the last mapping call. Ordinary standalone mappers keep their tables.
     */
    @Override
    public void close() {

        if (tables != null) {
            tables.release();
            tables = null;
            mapped = null;
            mappedSplines = null;
        }
    }

    public int preparedEntries() {

        return mapped.size();
    }

    public int splineEntries() {

        return mappedSplines.size();
    }

    public int adaptedSplineEntries() {

        return splinePreparation.size();
    }

    @Override
    public DensityFunction apply(DensityFunction source) {

        if (mapped == null) {
            throw new IllegalStateException("Density mapping preparation has finished");
        }

        var found = mapped.get(source);
        if (found != null) {
            return found;
        }

        // C2ME compiles the router, then calls RTG's own nodes one sample at a time. Terrain chunks
        // sample the original graph instead, so the per-chunk caches and spline shortcuts still run.
        // Structure columns keep the compiled function: rebuilding the graph for every column stalls spawn.
        if (COMPILED != null && COMPILED.isInstance(source)) {
            if (StructureHeightCache.current() != null) {
                var result = delegate.apply(source);
                mapped.put(source, result);
                if (preparedOutputs) {
                    mapped.putIfAbsent(result, result);
                }

                return result;
            }

            mapped.put(source, source);
            DensityFunction original = RiverRouting.compiledOriginal(source);
            if (original == null || original == source || COMPILED.isInstance(original)) {
                DensityFunction result = source.mapChildren(delegate);
                mapped.put(source, result);
                if (preparedOutputs) {
                    mapped.putIfAbsent(result, result);
                }

                return result;
            }

            DensityFunction result = apply(original);
            mapped.put(source, result);
            return result;
        }

        // Match native post-order traversal, but check source identity before descending.
        DensityFunction children;
        if (source instanceof DensityFunctions.Spline spline) {
            children = new DensityFunctions.Spline(mapSpline(spline.spline()));
        }
        else {
            children = source.mapChildren(this);
        }

        var result = delegate.apply(children);
        if (chunkColumns && result instanceof ExactHorizontalCache cache) {
            result = new ChunkHorizontalCache(cache.argument());
        }

        if (directSplines && result instanceof DensityFunctions.Spline spline) {

            // Repeated immutable subtrees share preparation only within this mapping.
            result = splinePreparation.adapt(spline);
        }

        if (constantChains) {
            result = ConstantChainDensity.adapt(result);
        }

        if (scratchAddition) {
            result = ScratchAdditionDensity.adapt(result);
        }

        mapped.put(source, result);

        // Only for the same NoiseChunk wrapping operation: its outputs are already prepared.
        if (preparedOutputs) {
            mapped.putIfAbsent(result, result);
        }

        return result;
    }

    private DensityFunctions.Spline.Coordinate mapCoordinate(DensityFunctions.Spline.Coordinate coordinate) {

        DensityFunction function = apply(coordinate.function());
        if (function == coordinate.function()) {
            return coordinate;
        }

        return new DensityFunctions.Spline.Coordinate(function);
    }

    private CubicSpline<DensityFunctions.Spline.Coordinate> mapSpline(
        CubicSpline<DensityFunctions.Spline.Coordinate> source) {

        // Constants are already final and don't need a mapping entry.
        if (source instanceof CubicSpline.Constant<DensityFunctions.Spline.Coordinate>) {
            return source;
        }

        var found = mappedSplines.get(source);
        if (found != null) {
            return found;
        }

        CubicSpline<DensityFunctions.Spline.Coordinate> result;
        if (source instanceof CubicSpline.Multipoint<DensityFunctions.Spline.Coordinate> multi) {

            // Match native coordinate-before-children traversal and recompute mapped bounds.
            var coordinate = mapCoordinate(multi.coordinate());
            var builder = ImmutableList.<CubicSpline<DensityFunctions.Spline.Coordinate>>builderWithExpectedSize(
                multi.values().size());
            if (multi.values() instanceof RandomAccess) {
                for (int i = 0; i < multi.values().size(); i++) {
                    builder.add(mapSpline(multi.values().get(i)));
                }
            }
            else {
                for (var child : multi.values()) {
                    builder.add(mapSpline(child));
                }
            }

            var values = builder.build();
            result = new CubicSpline.Multipoint<>(coordinate, multi.locations(), values, multi.derivatives());
        }
        else {

            // Third-party spline implementations retain their own mapping behaviour.
            result = source.mapCoordinates(this::mapCoordinate);
        }

        mappedSplines.put(source, result);
        return result;
    }

    @Override
    public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {

        return delegate.visitNoise(noise);
    }

    public NoiseRouter map(NoiseRouter r) {

        return new NoiseRouter(apply(r.barrierNoise()), apply(r.fluidLevelFloodednessNoise()),
            apply(r.fluidLevelSpreadNoise()), apply(r.lavaNoise()),
            apply(r.temperature()), apply(r.vegetation()), apply(r.continents()), apply(r.erosion()), apply(r.depth()),
            apply(r.ridges()),
            apply(r.preliminarySurfaceLevel()), apply(r.finalDensity()), apply(r.veinToggle()), apply(r.veinRidged()),
            apply(r.veinGap()));
    }
}
