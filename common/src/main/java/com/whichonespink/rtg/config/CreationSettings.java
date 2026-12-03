package com.whichonespink.rtg.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Stores the player-facing layout controls saved with an RTG world's creation settings.
 * The shared ranges define defaults and limits for typed config reads and editor controls, and the
 * codec carries the values in saved world data.
 *
 * <p>Applying these settings replaces the corresponding fields in an authored WorldLayoutSettings
 * value. Land/ocean balance becomes a signed bias, and river spacing becomes a logarithmic spread.
 * Neither control promises a particular percentage of terrain coverage.
 */
public record CreationSettings(double biomeRegionSize, double continentalSize, double landOceanBalance,
                               double riverSpacing, Boolean undergroundRivers) {

    public CreationSettings(double biomeRegionSize, double continentalSize, double landOceanBalance,
                            double riverSpacing) {

        this(biomeRegionSize, continentalSize, landOceanBalance, riverSpacing, true);
    }

    public static final Codec<CreationSettings> CODEC =
        RecordCodecBuilder.create(instance -> instance.group(
            Codec.doubleRange(.5, 2).fieldOf("biome_region_size").forGetter(CreationSettings::biomeRegionSize),
            Codec.doubleRange(.5, 2).fieldOf("continental_size").forGetter(CreationSettings::continentalSize),
            Codec.doubleRange(-1, 1).fieldOf("land_ocean_balance").forGetter(CreationSettings::landOceanBalance),
            Codec.doubleRange(.5, 2).fieldOf("river_spacing").forGetter(CreationSettings::riverSpacing),
            Codec.BOOL.optionalFieldOf("underground_rivers", true).forGetter(CreationSettings::undergroundRivers)
        ).apply(instance, CreationSettings::new));

    // Public balance is a signed bias, not a promised percentage of ocean coverage.
    public WorldLayoutSettings apply(WorldLayoutSettings authored) {

        return authored.withClimateBreadth(biomeRegionSize).withContinentalBreadth(continentalSize)
            .withLandBias(landOceanBalance * .3).withRiverSpread(10 * Math.log(riverSpacing) / Math.log(2))
            .withUndergroundRivers(authored.undergroundRivers().withEnabled(undergroundRivers));
    }

    public static final Range BIOME_REGION_SIZE = new Range("biome_region_size", 1, .5, 2);
    public static final Range CONTINENTAL_SIZE = new Range("continental_size", 1, .5, 2);
    public static final Range LAND_OCEAN_BALANCE = new Range("land_ocean_balance", 0, -1, 1);
    public static final Range RIVER_SPACING = new Range("river_spacing", 1, .5, 2);

    public CreationSettings {

        if (undergroundRivers == null) {
            undergroundRivers = true;
        }

        BIOME_REGION_SIZE.requireValid(biomeRegionSize);
        CONTINENTAL_SIZE.requireValid(continentalSize);
        LAND_OCEAN_BALANCE.requireValid(landOceanBalance);
        RIVER_SPACING.requireValid(riverSpacing);
    }

    public static CreationSettings read(ConfigValues values) {

        return new CreationSettings(values.number(BIOME_REGION_SIZE), values.number(CONTINENTAL_SIZE),
            values.number(LAND_OCEAN_BALANCE), values.number(RIVER_SPACING), values.bool("underground_rivers", true));
    }

    public static CreationSettings defaults() {

        return new CreationSettings(BIOME_REGION_SIZE.defaultValue(), CONTINENTAL_SIZE.defaultValue(),
            LAND_OCEAN_BALANCE.defaultValue(), RIVER_SPACING.defaultValue());
    }

    public record Range(String key, double defaultValue, double minimum, double maximum) {

        public Range {

            if (key == null || key.isBlank() || !Double.isFinite(minimum) || !Double.isFinite(maximum)
                || minimum > maximum || !Double.isFinite(defaultValue)
                || defaultValue < minimum || defaultValue > maximum) {
                throw new IllegalArgumentException("Invalid config range: " + key);
            }
        }

        public boolean accepts(double value) {

            return Double.isFinite(value) && value >= minimum && value <= maximum;
        }

        public double valueOrDefault(double value) {

            if (accepts(value)) {
                return value;
            }

            return defaultValue;
        }

        private void requireValid(double value) {

            if (!accepts(value)) {
                throw new IllegalArgumentException(key + " must be finite and between " + minimum + " and " + maximum);
            }
        }
    }
}
