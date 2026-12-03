package com.whichonespink.rtg.generation;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;

/**
 * Wraps a native aquifer to keep shallow river, lake and marsh water continuous.
 * Solid terrain delegates to the native aquifer. Covered river water retains a thin solid foundation.
 *
 * <p>Non-positive density below sea level can use the fluid picker when nominal terrain and geographic masks
 * identify a submerged surface-water column. Rivers and lakes allow a small bed tolerance, while marsh
 * correction is restricted to the top four blocks. This doesn't flood the full underground column.
 *
 * <p>Covered rivers additionally fill existing air in a shallow footprint around the passage edge.
 * Its horizontal decisions use a separate bounded table owned by this aquifer.
 *
 * <p>The wrapper caches its latest column and optionally a keyed 256-slot table for its owning NoiseChunk.
 * The forced flag describes the most recent substance result and suppresses scheduled fluid updates only
 * for that replacement. Other fluid-update decisions remain native.
 */
public final class SurfaceWaterAquifer implements Aquifer {

    private final Aquifer nativeAquifer;
    private final RandomState random;
    private final NoiseGeneratorSettings settings;
    private final Aquifer.FluidPicker fluids;
    private final RiverRouting routing;
    private final boolean cacheColumns;
    private boolean forced;
    private int lastX = Integer.MIN_VALUE;
    private int lastZ = Integer.MIN_VALUE;
    private double floor;
    private boolean river;
    private boolean marsh;

    // Lazily allocated only when shallow air/water needs a river decision.
    // One slot per local column. Full keys also keep atypical wider queries exact.
    private long[] columnKeys;
    private double[] floors;
    private byte[] kinds; // 0 unknown, 1 other, 2 river/lake, 3 marsh

    private final RiverBedSupport riverBed;

    public SurfaceWaterAquifer(Aquifer nativeAquifer, RandomState random, NoiseGeneratorSettings settings,
                               Aquifer.FluidPicker fluids, RiverRouting routing, boolean cacheColumns) {

        this.nativeAquifer = nativeAquifer;
        this.random = random;
        this.settings = settings;
        this.fluids = fluids;
        this.routing = routing;
        this.cacheColumns = cacheColumns;
        this.riverBed = new RiverBedSupport(routing, random.sampler().depth(), settings.seaLevel(), cacheColumns);
    }

    @Override
    public BlockState computeSubstance(DensityFunction.FunctionContext context, double density) {

        forced = false;
        int y = context.blockY();
        int sea = settings.seaLevel();

        if (density <= 0 && riverBed.supports(context.blockX(), y, context.blockZ())) {
            forced = true;
            return settings.defaultBlock();
        }

        if (density <= 0 && y > sea - 8 && y < sea && passageWater(context, sea)) {
            forced = true;
            return fluids.computeFluid(context.blockX(), y, context.blockZ()).at(y);
        }

        if (density <= 0 && y > sea - 8 && y < sea + RiverPassageDensity.MAXIMUM_CLEARANCE
            && routing.passage().compute(context) < 0) {
            forced = true;
            if (y < sea) {
                return fluids.computeFluid(context.blockX(), y, context.blockZ()).at(y);
            }

            return Blocks.AIR.defaultBlockState();
        }

        // Positive density is real terrain. Only replace shallow aquifer decisions,
        // including their pressure barriers, within an already-submerged surface-water column.
        if (density <= 0 && y >= sea - 12 && y < sea) {
            if (lastX != context.blockX() || lastZ != context.blockZ()) {
                lastX = context.blockX();
                lastZ = context.blockZ();
                int slot = ((lastX & 15) << 4) | (lastZ & 15);
                long key = ((long) lastX << 32) | (lastZ & 0xffffffffL);
                if (cacheColumns && kinds != null && kinds[slot] != 0 && columnKeys[slot] == key) {
                    floor = floors[slot];
                    river = kinds[slot] == 2;
                    marsh = kinds[slot] == 3;
                }
                else {
                    var at = new DensityFunction.SinglePointContext(lastX, 128, lastZ);
                    floor = 128 + 128 * random.sampler().depth().compute(at);
                    var signals = TerrainSignals.sample(random.sampler(), lastX, lastZ);
                    river = floor < sea && (TerrainMasks.mask("rivers", signals) > .05
                        || TerrainMasks.lakeStrength(signals) > .05);
                    marsh = !river && floor < sea && routing.marsh().compute(at) > .05;
                    if (cacheColumns) {
                        if (kinds == null) {
                            columnKeys = new long[256];
                            floors = new double[256];
                            kinds = new byte[256];
                        }

                        columnKeys[slot] = key;
                        floors[slot] = floor;
                        if (river) {
                            kinds[slot] = 2;
                        }
                        else if (marsh) {
                            kinds[slot] = 3;
                        }
                        else {
                            kinds[slot] = 1;
                        }
                    }
                }
            }

            // Nominal bed tolerance covers the final density's small surface detail.
            // It deliberately doesn't flood the whole underground river column.
            // Marsh correction stays in the top four blocks and within one block of its nominal bed.
            if ((river && y >= Math.floor(floor) - 2)
                || (marsh && y >= sea - 4 && y >= Math.floor(floor) - 1)) {
                forced = true;
                return fluids.computeFluid(context.blockX(), y, context.blockZ()).at(y);
            }
        }

        return nativeAquifer.computeSubstance(context, density);
    }

    private boolean passageWater(DensityFunction.FunctionContext context, int sea) {

        return riverBed.water(context.blockX(), context.blockZ());
    }

    @Override
    public boolean shouldScheduleFluidUpdate() {

        return !forced && nativeAquifer.shouldScheduleFluidUpdate();
    }
}
