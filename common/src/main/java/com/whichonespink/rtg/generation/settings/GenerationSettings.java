package com.whichonespink.rtg.generation.settings;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.SurfaceSettings;
import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.surface.water.CoastalCliffPalettes;
import com.whichonespink.rtg.terrain.SimplexTuning;

/**
 * Collects the settings snapshot consumed by terrain assembly, surfaces, decoration and biome colours.
 * Named update methods construct a new snapshot while retaining the other groups.
 *
 * <p>The constructor fills missing groups with defaults and validates the scalar controls. Terrain modes
 * are nested: complete requires profiles, and profiles requires custom terrain. Preset factories construct
 * valid combinations rather than treating those flags as unrelated switches.
 *
 * <p>The mountain group holds global rock settings, while surface holds biome-specific choices and ground
 * treatments. The nested ranges provide validation limits and stable diagnostic IDs for authoring controls.
 * Ocean and shelf depth adjustments are views of the stored heights rather than separate saved fields.
 */
public record GenerationSettings(double elevation, double factor, CoastSettings coast, Profiles profile,
                                 RockSurfaceSettings mountain, BiomeColourSettings colours, SimplexTuning simplex,
                                 RecipeBook decorations, WorldLayoutSettings world,
                                 SurfaceSettings surface) {

    public static final Range ELEVATION = new Range(0, -.2, .2);
    public static final Range FACTOR = new Range(1, .5, 2);

    public GenerationSettings withElevation(double value) {

        return new GenerationSettings(value, factor, coast, profile,
            mountain, colours, simplex, decorations, world, surface);
    }

    public GenerationSettings withFactor(double value) {

        return new GenerationSettings(elevation, value, coast,
            profile, mountain, colours, simplex, decorations, world, surface);
    }

    public GenerationSettings withCoast(CoastSettings value) {

        return new GenerationSettings(elevation, factor, value,
            profile, mountain, colours, simplex, decorations, world, surface);
    }

    public GenerationSettings withProfile(Profiles value) {

        return new GenerationSettings(elevation, factor, coast, value,
            mountain, colours, simplex, decorations, world, surface);
    }

    public GenerationSettings withSurface(SurfaceSettings tuning) {

        return new GenerationSettings(elevation, factor, coast,
            profile, mountain, colours, simplex, decorations, world, tuning);
    }

    public GenerationSettings withWorld(WorldLayoutSettings value) {

        return new GenerationSettings(elevation, factor, coast,
            profile, mountain, colours, simplex, decorations, value, surface);
    }

    public GenerationSettings withDecorations(RecipeBook value) {

        return new GenerationSettings(elevation, factor, coast,
            profile, mountain, colours, simplex, value, world, surface);
    }

    public GenerationSettings withSimplex(SimplexTuning value) {

        return new GenerationSettings(elevation, factor, coast,
            profile, mountain, colours, value, decorations, world, surface);
    }

    public GenerationSettings withColours(BiomeColourSettings value) {

        return new GenerationSettings(elevation, factor, coast,
            profile, mountain, value, simplex, decorations, world, surface);
    }

    public GenerationSettings withMountain(RockSurfaceSettings value) {

        return new GenerationSettings(elevation, factor, coast,
            profile, value, colours, simplex, decorations, world, surface);
    }

    /**
     * Target ledge heights above sea level, independent of coastal eligibility.
     */
    public record CliffHeights(double minimum, double maximum, CliffSurface surfaces) {

        public static final double DEFAULT_MINIMUM = 24.0;
        public static final double DEFAULT_MAXIMUM = 48.0;

        public CliffHeights(double minimum, double maximum) {

            this(minimum, maximum, CliffSurface.STYLED);
        }

        public CliffHeights {

            if (surfaces == null) {
                surfaces = CliffSurface.STYLED;
            }

            if (!Double.isFinite(minimum) || !Double.isFinite(maximum)
                || minimum < 0 || maximum > 64 || minimum > maximum) {
                throw new IllegalArgumentException("Cliff heights must satisfy 0 <= minimum <= maximum <= 64");
            }
        }

        public static CliffHeights defaults() {

            return new CliffHeights(DEFAULT_MINIMUM, DEFAULT_MAXIMUM);
        }
    }

    public enum CliffSurface {

        BIOME, STYLED
    }

    public record CoastSettings(double oceanFloor, double shelfHeight, double oceanAt, double landAt,
                                CliffHeights cliffs, CoastalCliffPalettes palettes) {

        public CoastSettings(double oceanFloor, double shelfHeight, double oceanAt, double landAt,
                             CliffHeights cliffs) {

            this(oceanFloor, shelfHeight, oceanAt, landAt, cliffs, CoastalCliffPalettes.defaults());
        }

        public static final Range OCEAN_FLOOR = new Range(10, -30, 50);
        public static final Range SHELF_HEIGHT = new Range(11, 14, 62);
        public static final Range OCEAN_AT = new Range(12, -.4, -.12);
        public static final Range LAND_AT = new Range(13, .02, .5);

        public CoastSettings(double oceanFloor, double shelfHeight, double oceanAt, double landAt) {

            this(oceanFloor, shelfHeight, oceanAt, landAt, CliffHeights.defaults());
        }

        public CoastSettings {

            OCEAN_FLOOR.validate(oceanFloor);
            SHELF_HEIGHT.validate(shelfHeight);
            OCEAN_AT.validate(oceanAt);
            LAND_AT.validate(landAt);
            if (palettes == null) {
                palettes = CoastalCliffPalettes.defaults();
            }

            if (cliffs == null) {
                cliffs = CliffHeights.defaults();
            }
        }

        public CoastSettings withOceanFloor(double value) {

            return new CoastSettings(value, shelfHeight, oceanAt, landAt, cliffs, palettes);
        }

        public CoastSettings withShelfHeight(double value) {

            return new CoastSettings(oceanFloor, value, oceanAt, landAt, cliffs, palettes);
        }

        public CoastSettings withOceanAt(double value) {

            return new CoastSettings(oceanFloor, shelfHeight, value, landAt, cliffs, palettes);
        }

        public CoastSettings withLandAt(double value) {

            return new CoastSettings(oceanFloor, shelfHeight, oceanAt, value, cliffs, palettes);
        }

        public CoastSettings withCliffs(CliffHeights value) {

            return new CoastSettings(oceanFloor, shelfHeight, oceanAt, landAt, value, palettes);
        }

        public CoastSettings withPalettes(CoastalCliffPalettes value) {

            return new CoastSettings(oceanFloor, shelfHeight, oceanAt, landAt, cliffs, value);
        }

        public static CoastSettings defaults() {

            return new CoastSettings(30, 54, -.19, .18);
        }
    }

    /**
     * Depth controls are views of existing heights. Old saves keep their exact settings.
     */
    public double oceanDepthAdjustment() {

        return CoastSettings.defaults().oceanFloor() - coast.oceanFloor();
    }

    public double shelfDepthAdjustment() {

        return CoastSettings.defaults().shelfHeight() - coast.shelfHeight();
    }

    public GenerationSettings withOceanDepthAdjustment(double blocks) {

        return withCoast(coast.withOceanFloor(CoastSettings.defaults().oceanFloor() - blocks));
    }

    public GenerationSettings withShelfDepthAdjustment(double blocks) {

        return withCoast(coast.withShelfHeight(CoastSettings.defaults().shelfHeight() - blocks));
    }

    public record Profiles(double plainsHeight, double plainsRelief, double mountainHeight, double mountainRelief,
                           double scale) {

        public static final Range PLAINS_HEIGHT = new Range(14, 68, 100);
        public static final Range PLAINS_RELIEF = new Range(15, 0, 16);
        public static final Range MOUNTAIN_HEIGHT = new Range(16, 140, 210);
        public static final Range MOUNTAIN_RELIEF = new Range(17, 20, 85);
        public static final Range SCALE = new Range(18, .3, 1.5);

        public Profiles {

            PLAINS_HEIGHT.validate(plainsHeight);
            PLAINS_RELIEF.validate(plainsRelief);
            MOUNTAIN_HEIGHT.validate(mountainHeight);
            MOUNTAIN_RELIEF.validate(mountainRelief);
            SCALE.validate(scale);
        }

        public Profiles withPlainsHeight(double value) {

            return new Profiles(value, plainsRelief, mountainHeight, mountainRelief, scale);
        }

        public Profiles withPlainsRelief(double value) {

            return new Profiles(plainsHeight, value, mountainHeight, mountainRelief, scale);
        }

        public Profiles withMountainHeight(double value) {

            return new Profiles(plainsHeight, plainsRelief, value, mountainRelief, scale);
        }

        public Profiles withMountainRelief(double value) {

            return new Profiles(plainsHeight, plainsRelief, mountainHeight, value, scale);
        }

        public Profiles withScale(double value) {

            return new Profiles(plainsHeight, plainsRelief, mountainHeight, mountainRelief, value);
        }

        public static Profiles defaults() {

            return new Profiles(80, 6, 180, 65, .65);
        }
    }

    public static GenerationSettings completePreset() {

        return new GenerationSettings(0, 1, CoastSettings.defaults(),
            Profiles.defaults(), RockSurfaceSettings.defaults(),
            BiomeColourSettings.defaults(), SimplexTuning.defaults(), RecipeBook.empty(),
            WorldLayoutSettings.defaults(), SurfaceSettings.defaults());
    }

    public GenerationSettings {

        if (surface == null) {
            surface = SurfaceSettings.defaults();
        }

        if (world == null) {
            world = WorldLayoutSettings.defaults();
        }

        if (decorations == null) {
            decorations = RecipeBook.empty();
        }

        if (simplex == null) {
            simplex = SimplexTuning.defaults();
        }

        if (colours == null) {
            colours = BiomeColourSettings.defaults();
        }

        if (mountain == null) {
            mountain = RockSurfaceSettings.defaults();
        }

        ELEVATION.validate(elevation);
        FACTOR.validate(factor);

        if (coast == null) {
            coast = CoastSettings.defaults();
        }

        if (profile == null) {
            profile = Profiles.defaults();
        }
    }

    /**
     * Validation limits shared with editors. Diagnostic IDs retain existing error messages.
     */
    public record Range(int diagnosticId, double minimum, double maximum) {

        private void validate(double value) {

            if (!Double.isFinite(value) || value < minimum || value > maximum) {
                throw new IllegalArgumentException("Invalid terrain setting " + diagnosticId);
            }
        }
    }
}
