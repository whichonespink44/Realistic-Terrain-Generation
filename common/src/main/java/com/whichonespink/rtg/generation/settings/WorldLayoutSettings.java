package com.whichonespink.rtg.generation.settings;

import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;

/**
 * Stores broad world-layout controls and optional single-biome selection.
 * Climate and continental breadths are multipliers, land bias is an offset, and river spread is converted
 * to an exponential breadth by riverBreadth().
 *
 * <p>The constructor validates ranges and accepts only biome names in the placement catalogue.
 * Missing breadth fields from older data become neutral multipliers. Update methods return new values,
 * and organisedLand is retained alongside the layout controls for consumers that use it.
 */
public record WorldLayoutSettings(boolean singleBiome, String biome, double climateBreadth, double landBias,
                                  double continentalBreadth, double riverSpread, boolean organisedLand,
                                  UndergroundRiverSettings undergroundRivers) {

    public WorldLayoutSettings(boolean singleBiome, String biome, double climateBreadth, double landBias,
                               double continentalBreadth, double riverSpread, boolean organisedLand) {

        this(singleBiome, biome, climateBreadth, landBias, continentalBreadth, riverSpread, organisedLand,
            UndergroundRiverSettings.defaults());
    }

    public WorldLayoutSettings withUndergroundRivers(UndergroundRiverSettings value) {

        return new WorldLayoutSettings(singleBiome, biome, climateBreadth, landBias, continentalBreadth,
            riverSpread, organisedLand, value);
    }

    public WorldLayoutSettings(boolean singleBiome, String biome) {

        this(singleBiome, biome, 1, 0, 1, 0, false);
    }

    public WorldLayoutSettings withOrganisedLand(boolean value) {

        return new WorldLayoutSettings(singleBiome, biome, climateBreadth, landBias, continentalBreadth, riverSpread, value, undergroundRivers);
    }

    public static double breadth(double adjustment) {

        return Math.pow(2, adjustment / 10);
    }

    public double continentalAdjustment() {

        return 10 * Math.log(continentalBreadth) / Math.log(2);
    }

    public double landAdjustment() {

        return landBias / .03;
    }

    public double riverBreadth() {

        return breadth(riverSpread);
    }

    public WorldLayoutSettings withRiverSpread(double value) {

        return new WorldLayoutSettings(singleBiome, biome, climateBreadth, landBias, continentalBreadth, value, organisedLand, undergroundRivers);
    }

    public WorldLayoutSettings withContinentalBreadth(double value) {

        return new WorldLayoutSettings(singleBiome, biome, climateBreadth, landBias, value, riverSpread, organisedLand, undergroundRivers);
    }

    public WorldLayoutSettings withClimateBreadth(double value) {

        return new WorldLayoutSettings(singleBiome, biome, value, landBias, continentalBreadth, riverSpread, organisedLand, undergroundRivers);
    }

    public WorldLayoutSettings withLandBias(double value) {

        return new WorldLayoutSettings(singleBiome, biome, climateBreadth, value, continentalBreadth, riverSpread,
            organisedLand, undergroundRivers);
    }

    public WorldLayoutSettings {

        if (undergroundRivers == null) {
            undergroundRivers = UndergroundRiverSettings.defaults();
        }

        if (!Double.isFinite(riverSpread) || riverSpread < -20 || riverSpread > 20) {
            throw new IllegalArgumentException("Invalid river spread");
        }

        if (continentalBreadth == 0) {
            continentalBreadth = 1; // Missing in older drafts.
        }

        if (!Double.isFinite(continentalBreadth) || continentalBreadth < .25 || continentalBreadth > 4) {
            throw new IllegalArgumentException("Invalid continental breadth");
        }

        if (!Double.isFinite(landBias) || landBias < -.6 || landBias > .6) {
            throw new IllegalArgumentException("Invalid land bias");
        }

        if (climateBreadth == 0) {
            climateBreadth = 1; // Missing field in older saved drafts.
        }

        if (!Double.isFinite(climateBreadth) || climateBreadth < .5 || climateBreadth > 4) {
            throw new IllegalArgumentException("Invalid climate breadth");
        }

        if (biome == null) {
            biome = "forest";
        }

        if (!BiomeRelationships.defaults().group("catalogue").contains(biome)) {
            throw new IllegalArgumentException("Unsupported test biome: " + biome);
        }
    }

    public static WorldLayoutSettings defaults() {

        return new WorldLayoutSettings(false, "forest");
    }
}
