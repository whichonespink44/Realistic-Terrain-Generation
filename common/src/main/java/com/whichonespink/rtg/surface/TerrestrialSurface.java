package com.whichonespink.rtg.surface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.surface.SurfaceBook.Rule;

public record TerrestrialSurface(Mode mode, Rock rock, Snow snow, boolean rockFirst,
                                 Underwater underwater) {

    public TerrestrialSurface(Mode mode, Rock rock, Snow snow, boolean rockFirst) {

        this(mode, rock, snow, rockFirst, null);
    }

    public record Underwater(int reach, boolean mixes, boolean filler, boolean terrestrialFirst) {

        public static final int MAX_REACH = 16;
        public static final Underwater OFF = new Underwater(0, false, false, false);

        public Underwater {

            if (reach < 0 || reach > MAX_REACH) {
                throw new IllegalArgumentException("Underwater reach must be between 0 and 16 blocks");
            }
        }
    }

    public Underwater shallows() {

        return underwater == null ? Underwater.OFF : underwater;
    }

    public TerrestrialSurface underwater(Underwater value) {

        return new TerrestrialSurface(mode, rock, snow, rockFirst, value);
    }

    public enum Mode {INHERIT, EXTEND, REPLACE}

    public enum Target {BASE, SELECTED, ANY}

    public TerrestrialSurface {

        Objects.requireNonNull(mode);
        if (Underwater.OFF.equals(underwater)) {
            underwater = null;
        }

        rock = rock == null ? Rock.defaults() : rock;
        snow = snow == null ? Snow.defaults() : snow;
    }

    public TerrestrialSurface mode(Mode value) {

        return new TerrestrialSurface(value, rock, snow, rockFirst, underwater);
    }

    public TerrestrialSurface rock(Rock value) {

        return new TerrestrialSurface(mode, value, snow, rockFirst, underwater);
    }

    public TerrestrialSurface snow(Snow value) {

        return new TerrestrialSurface(mode, rock, value, rockFirst, underwater);
    }

    public record Options(Target target, String filler, int depth, List<String> eligibleFiller) {

        public Options {

            Objects.requireNonNull(target);
            filler = filler == null ? "" : filler;
            if (!filler.isEmpty()) {
                Identifier.parse(filler);
            }

            eligibleFiller = eligibleFiller == null ? List.of() : List.copyOf(eligibleFiller);
            if (depth < -1 || depth > 16 || eligibleFiller.size() > 32) {
                throw new IllegalArgumentException("Invalid surface filler");
            }

            for (String id : eligibleFiller) {
                Identifier.parse(id);
            }
        }

        public static Options defaults(Target target) {

            return new Options(target, "", -1, List.of());
        }

        public boolean overridesFiller() {

            return depth >= 0 || !filler.isEmpty();
        }
    }

    public record Rock(boolean enabled, String base, int depth, List<Rule> mixes, Map<String, String> dark) {

        public Rock(boolean enabled, String base, int depth, List<Rule> mixes) {

            this(enabled, base, depth, mixes, null);
        }

        public Rock {

            if (dark == null || dark.isEmpty()) {
                dark = null;
            }
            else {
                for (var entry : dark.entrySet()) {
                    Identifier.parse(entry.getKey());
                    Identifier.parse(entry.getValue());
                }

                dark = Collections.unmodifiableMap(new TreeMap<>(dark));
            }

            base = base == null ? "" : base;
            if (!base.isEmpty()) {
                Identifier.parse(base);
            }

            mixes = mixes == null ? List.of() : List.copyOf(mixes);
            if (mixes.size() > 32 || depth < 1 || depth > 64) {
                throw new IllegalArgumentException("Invalid rock shading");
            }
        }

        public static Rock defaults() {

            return new Rock(false, "", 6, List.of());
        }

        public Rock mixes(List<Rule> value) {

            return new Rock(enabled, base, depth, value, dark);
        }

        public Rock alternate(String normal, String replacement) {

            var blocks = new TreeMap<String, String>();
            if (dark != null) {
                blocks.putAll(dark);
            }

            if (replacement.isEmpty() || replacement.equals(normal)) {
                blocks.remove(normal);
            }
            else {
                blocks.put(normal, replacement);
            }

            return new Rock(enabled, base, depth, mixes, blocks);
        }
    }

    public record Snow(boolean climate, boolean relative, int height, SnowLineSettings line,
                       double variation, double scale, double coverage, double patchScale,
                       double detailScale, double detailStrength, TerrainConditions terrain) {

        public Snow {

            Objects.requireNonNull(line);
            terrain = terrain == null ? TerrainConditions.noise() : terrain;
            check(height, -4096, 4096);
            check(variation, 0, 85);
            check(scale, 2, 256);
            check(coverage, 0, 1);
            check(patchScale, 4, 256);
            check(detailScale, 2, 64);
            check(detailStrength, 0, 1);
        }

        public static Snow defaults() {

            return new Snow(false, false, 190, new SnowLineSettings(false, 190, 336, -.45, .15, 48, 12, 3),
                0, 32, 1, 32, 8, .2, null);
        }

        public Snow line(SnowLineSettings value) {

            return new Snow(climate, relative, height, value, variation, scale, coverage, patchScale, detailScale,
                detailStrength, terrain);
        }

        public Snow terrain(TerrainConditions value) {

            return new Snow(climate, relative, height, line, variation, scale, coverage, patchScale, detailScale,
                detailStrength, value);
        }

        private static void check(double value, double min, double max) {

            if (!Double.isFinite(value) || value < min || value > max) {
                throw new IllegalArgumentException("Invalid snow cover value");
            }
        }
    }

    public static List<Rule> copies(List<Rule> rules) {

        var result = new ArrayList<Rule>();
        for (Rule rule : rules) {
            result.add(rule.duplicate());
        }

        return List.copyOf(result);
    }
}
