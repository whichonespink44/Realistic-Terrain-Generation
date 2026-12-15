package com.whichonespink.rtg.workbench.editor.terrain;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Maps terrain settings to the controls used by the Workbench editor and terrain preview.
 *
 * <p>It supplies mode-specific control order, labels, ranges, display units and immutable setting
 * updates.</p>
 *
 * <p>Conversions such as the river-spacing preset translate displayed controls into world settings.
 * Terrain construction and noise evaluation remain in RTG's generation code.</p>
 */
public final class WorkbenchTerrainControls {

    public static final ControlDef[] ALL = ControlDef.values();

    public static ControlDef[] forSettings(GenerationSettings settings) {

        return ALL;
    }

    public enum ControlDef {
        ELEVATION(GenerationSettings::elevation, GenerationSettings::withElevation, GenerationSettings.ELEVATION, "Global elevation", " offset", "Global control: affects oceans too. Leave at zero for the coast-preserving experiment."),
        FACTOR(GenerationSettings::factor, GenerationSettings::withFactor, GenerationSettings.FACTOR, "Global density factor", "x", "Global density response: leave at one for the coast-preserving experiment."),
        OCEAN_FLOOR(s -> s.coast().oceanFloor(), (s, v) -> s.withCoast(s.coast().withOceanFloor(v)), GenerationSettings.CoastSettings.OCEAN_FLOOR, "Ocean floor height", " blocks", "Nominal deep ocean floor Y. Native density detail means actual heights vary."),
        SHELF_HEIGHT(s -> s.coast().shelfHeight(), (s, v) -> s.withCoast(s.coast().withShelfHeight(v)), GenerationSettings.CoastSettings.SHELF_HEIGHT, "Ocean shelf height", " blocks", "Nominal seabed Y at the ocean edge before the blend into inland terrain."),
        OCEAN_AT(s -> s.coast().oceanAt(), (s, v) -> s.withCoast(s.coast().withOceanAt(v)), GenerationSettings.CoastSettings.OCEAN_AT, "Ocean edge signal", " offset", "Continentality where the ocean profile starts blending into land. Not distance from water."),
        LAND_AT(s -> s.coast().landAt(), (s, v) -> s.withCoast(s.coast().withLandAt(v)), GenerationSettings.CoastSettings.LAND_AT, "Full inland signal", " offset", "Continentality where the base inland terrain reaches full influence. Larger values broaden the transition."),
        PLAINS_HEIGHT(s -> s.profile().plainsHeight(), (s, v) -> s.withProfile(s.profile().withPlainsHeight(v)), GenerationSettings.Profiles.PLAINS_HEIGHT, "Plains height", " blocks", "Nominal lowland height. Actual ground includes native density detail."),
        PLAINS_RELIEF(s -> s.profile().plainsRelief(), (s, v) -> s.withProfile(s.profile().withPlainsRelief(v)), GenerationSettings.Profiles.PLAINS_RELIEF, "Plains relief", " blocks", "Broad lowland undulation in blocks; small values give quieter plains."),
        MOUNTAIN_HEIGHT(s -> s.profile().mountainHeight(), (s, v) -> s.withProfile(s.profile().withMountainHeight(v)), GenerationSettings.Profiles.MOUNTAIN_HEIGHT, "Mountain base height", " blocks", "Nominal base of the rugged mountain profile, before ridge relief."),
        MOUNTAIN_RELIEF(s -> s.profile().mountainRelief(), (s, v) -> s.withProfile(s.profile().withMountainRelief(v)), GenerationSettings.Profiles.MOUNTAIN_RELIEF, "Mountain relief", " blocks", "Height added by the broad ridge field, not extra random block noise."),
        SCALE(s -> s.profile().scale(), (s, v) -> s.withProfile(s.profile().withScale(v)), GenerationSettings.Profiles.SCALE, "Region noise scale", "x", "Scale of the shared erosion-derived region signal. Lower values produce larger regions.");

        public final Accessor accessor;
        public final Transformer transformer;
        public final GenerationSettings.Range range;
        public final String label;
        public final String unit;
        public final String helpMessage;

        ControlDef(Accessor accessor, Transformer transformer, GenerationSettings.Range range, String label, String unit, String helpMessage) {

            this.accessor = accessor;
            this.transformer = transformer;
            this.range = range;
            this.label = label;
            this.unit = unit;
            this.helpMessage = helpMessage;
        }

        public double minimum() {

            return range.minimum();
        }

        public double maximum() {

            return range.maximum();
        }

        public double value(GenerationSettings settings) {

            return accessor.get(settings);
        }

        public GenerationSettings edit(GenerationSettings settings, double value) {

            return transformer.transform(settings, value);
        }

        @FunctionalInterface
        public interface Accessor {

            double get(GenerationSettings settings);
        }

        @FunctionalInterface
        public interface Transformer {

            GenerationSettings transform(GenerationSettings settings, double value);
        }
    }

    public static WorldLayoutSettings riverSpacingPreset(WorldLayoutSettings settings) {

        return settings.withRiverSpread(10 * Math.log(1.6) / Math.log(2));
    }

    private WorkbenchTerrainControls() {

    }
}
