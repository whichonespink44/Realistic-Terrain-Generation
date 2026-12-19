package com.whichonespink.rtg.workbench.editor.surface;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.whichonespink.rtg.surface.TerrainConditions;
import com.whichonespink.rtg.surface.TerrainConditions.Condition;
import com.whichonespink.rtg.surface.TerrainConditions.Direction;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrainConditions.Preference;
import com.whichonespink.rtg.surface.TerrainConditions.Signal;

/**
 * Edits one mix. Slider callbacks always read the latest draft.
 */
final class MixTerrainEditor {

    private final SurfaceEditorView view;
    private final Supplier<TerrainConditions> read;
    private final Consumer<TerrainConditions> save;
    private Signal expanded;

    MixTerrainEditor(SurfaceEditorView view, Supplier<TerrainConditions> read, Consumer<TerrainConditions> save) {

        this.view = view;
        this.read = read;
        this.save = save;
    }

    void reset() {

        expanded = null;
    }

    void build() {

        var settings = read.get();
        String mode = switch (settings.distribution()) {
            case NOISE -> "Noise";
            case TERRAIN -> "Terrain";
            case NOISE_AND_TERRAIN -> "Noise + Terrain";
        };
        view.row("Distribution: " + mode, this::cycleMode);
        if (settings.distribution() == Distribution.NOISE) {
            return;
        }

        if (settings.hasPreferences()) {
            boolean terrain = settings.distribution() == Distribution.TERRAIN;
            double value = terrain ? settings.minimumSuitability() : settings.influence();
            String help = "Match at or above this weighted score.";
            if (!terrain) {
                help = "Expand patches on favoured ground and shrink them elsewhere. Restrictions always apply.";
            }

            view.number(terrain ? "Minimum suitability" : "Terrain influence", value * 100, 0, 100,
                help, this::strength, MixTerrainEditor::percent, this::resetStrength);
        }
        else if (settings.distribution() == Distribution.TERRAIN) {
            view.note("Every eligible block passing the limits matches. Add a preference to narrow the selection.");
        }

        view.heading("Terrain conditions");
        for (var signal : Signal.values()) {
            new Controls(signal).build();
        }
    }

    private static String percent(double value) {

        return String.format(Locale.ROOT, "%.1f%%", value);
    }

    private void cycleMode() {

        var old = read.get();
        var next = switch (old.distribution()) {
            case NOISE -> Distribution.TERRAIN;
            case TERRAIN -> Distribution.NOISE_AND_TERRAIN;
            case NOISE_AND_TERRAIN -> Distribution.NOISE;
        };
        save.accept(new TerrainConditions(next, old.conditions(), old.influence(), old.minimumSuitability()));
        view.rebuildEditor();
    }

    private void resetStrength() {

        strength(50);
    }

    private void strength(double percent) {

        var old = read.get();
        boolean terrain = old.distribution() == Distribution.TERRAIN;
        save.accept(new TerrainConditions(old.distribution(), old.conditions(),
            terrain ? old.influence() : percent / 100, terrain ? percent / 100 : old.minimumSuitability()));
    }

    private record Scale(String name, double min, double max, double start, double low, double high, double end) {

        Preference defaults(Direction direction, double weight) {

            return switch (direction) {
                case LOWER -> new Preference(direction, end, start, null, null, weight);
                case HIGHER -> new Preference(direction, start, end, null, null, weight);
                case RANGE -> new Preference(direction, start, low, high, end, weight);
            };
        }
    }

    private enum Field {
        MIN, MAX, WEIGHT, START, FULL, UPPER, END
    }

    private final class Controls {

        private final Signal signal;
        private final Scale scale;

        Controls(Signal signal) {

            this.signal = signal;
            scale = switch (signal) {
                case ELEVATION -> new Scale("Elevation", -128, 384, 64, 96, 128, 160);
                case LOCAL_SLOPE -> new Scale("Local slope", 0, 90, 10, 20, 30, 40);
                case BROAD_SLOPE -> new Scale("Broad slope", 0, 90, 2, 8, 15, 25);
                case SHELTER -> new Scale("Shelter", -64, 64, -12, -4, 4, 12);
                case ENCLOSURE -> new Scale("Enclosure", -64, 64, 0, 4, 8, 12);
                case RIVER_INFLUENCE -> new Scale("River influence", 0, 1, .1, .35, .65, .9);
                case VALLEY_INFLUENCE -> new Scale("Valley influence", 0, 1, .1, .35, .65, .9);
                case LAKE_INFLUENCE -> new Scale("Lake influence", 0, 1, .1, .35, .65, .9);
            };
        }

        private Condition current() {

            return read.get().conditions().getOrDefault(signal, new Condition(null, null, false, null));
        }

        private void update(Condition next) {

            var settings = read.get();
            var changed = settings.with(signal, next);
            save.accept(changed);
            if (settings.hasPreferences() != changed.hasPreferences()) {
                view.rebuildEditor();
            }
        }

        private void toggle() {

            expanded = expanded == signal ? null : signal;
            view.rebuildEditor();
        }

        private void changeReference() {

            var c = current();
            update(new Condition(c.minimum(), c.maximum(), !c.relativeToSea(), c.preference()));
            view.rebuildEditor();
        }

        private void minimum() {

            var c = current();
            Double value = null;
            if (c.minimum() == null) {
                value = c.maximum() == null ? scale.start() : Math.min(scale.start(), c.maximum());
            }

            update(new Condition(value, c.maximum(), c.relativeToSea(), c.preference()));
            view.rebuildEditor();
        }

        private void maximum() {

            var c = current();
            Double value = null;
            if (c.maximum() == null) {
                value = c.minimum() == null ? scale.end() : Math.max(scale.end(), c.minimum());
            }

            update(new Condition(c.minimum(), value, c.relativeToSea(), c.preference()));
            view.rebuildEditor();
        }

        private void cyclePreference() {

            var c = current();
            var p = c.preference();
            Preference next = null;
            if (p == null) {
                next = scale.defaults(Direction.LOWER, 1);
            }
            else if (p.direction() == Direction.LOWER) {
                next = new Preference(Direction.HIGHER, p.full(), p.start(), null, null, p.weight());
            }
            else if (p.direction() == Direction.HIGHER) {
                next = scale.defaults(Direction.RANGE, p.weight());
            }

            save.accept(read.get().with(signal, new Condition(c.minimum(), c.maximum(), c.relativeToSea(), next)));
            view.rebuildEditor();
        }

        void build() {

            var c = current();
            var p = c.preference();
            String preference = "Off";
            if (p != null) {
                preference = switch (p.direction()) {
                    case LOWER -> "Favour lower";
                    case HIGHER -> "Favour higher";
                    case RANGE -> "Favour range";
                };
            }

            String limits = c.minimum() != null || c.maximum() != null ? " [limits]" : "";
            view.row((expanded == signal ? "- " : "+ ") + scale.name() + limits + " / " + preference, this::toggle);
            if (expanded != signal) {
                return;
            }

            if (signal == Signal.ELEVATION) {
                view.row(c.relativeToSea() ? "Height relative to sea level" : "Absolute height", this::changeReference);
            }
            else if (signal == Signal.SHELTER) {
                view.note("Negative values indicate exposed ridges. Positive values indicate sheltered hollows.");
            }
            else if (signal == Signal.ENCLOSURE) {
                view.note(
                    "Higher values favour bowls with rising ground on at least three sides, sampled 64 blocks away.");
            }
            else if (signal == Signal.RIVER_INFLUENCE) {
                view.note("Higher values favour the river channel. Try Valley influence for a wider area.");
            }
            else if (signal == Signal.VALLEY_INFLUENCE) {
                view.note("Higher values favour the wider river valley. The width varies with terrain.");
            }
            else if (signal == Signal.LAKE_INFLUENCE) {
                view.note("Higher values favour lake basins. This measures basin strength, not distance to water.");
            }

            view.row(c.minimum() == null ? "Add minimum" : "Remove minimum", this::minimum);
            if (c.minimum() != null) {
                slider(Field.MIN, "Minimum", c.minimum(), scale.start());
            }

            view.row(c.maximum() == null ? "Add maximum" : "Remove maximum", this::maximum);
            if (c.maximum() != null) {
                slider(Field.MAX, "Maximum", c.maximum(), scale.end());
            }

            view.row("Preference: " + preference, this::cyclePreference);
            if (p == null) {
                return;
            }

            var defaults = scale.defaults(p.direction(), 1);
            boolean range = p.direction() == Direction.RANGE;
            slider(Field.WEIGHT, "Preference weight", p.weight(), 1);
            slider(Field.START, range ? "Lower start" : "Start", p.start(), defaults.start());
            slider(Field.FULL, range ? "Lower full strength" : "Full strength", p.full(), defaults.full());
            if (range) {
                slider(Field.UPPER, "Upper full strength", p.upperFull(), defaults.upperFull());
                slider(Field.END, "Upper end", p.end(), defaults.end());
            }
        }

        private void slider(Field field, String label, double value, double reset) {

            var control = new Control(field, reset);
            boolean weight = field == Field.WEIGHT;
            double min = weight ? 0 : Math.min(scale.min(), value);
            double max = weight ? Math.max(10, value) : Math.max(scale.max(), value);
            view.number(label, value, min, max, control.help(), control::set, control::format, control::reset);
        }

        private final class Control {

            private final Field field;
            private final double initial;

            Control(Field field, double initial) {

                this.field = field;
                this.initial = initial;
            }

            String help() {

                return switch (field) {
                    case MIN, MAX -> "Inclusive limit. Blocks outside the limits are always excluded.";
                    case WEIGHT -> "Relative to the other preferences. Zero ignores this preference.";
                    case START, END -> "Preference reaches zero here. Hard limits are separate.";
                    case FULL, UPPER -> "Preference reaches full strength here.";
                };
            }

            void reset() {

                set(initial);
            }

            private double constrained(double value) {

                var c = current();
                var p = c.preference();
                double step = signal == Signal.ELEVATION ? 1 : .01;
                if (signal == Signal.ELEVATION && field != Field.WEIGHT) {
                    value = Math.round(value);
                }

                return switch (field) {
                    case MIN -> c.maximum() == null ? value : Math.min(value, c.maximum());
                    case MAX -> c.minimum() == null ? value : Math.max(value, c.minimum());
                    case WEIGHT -> value;
                    case START -> {
                        if (p.direction() == Direction.LOWER) {
                            yield Math.max(value, p.full() + step);
                        }

                        yield Math.min(value, p.full() - step);
                    }
                    case FULL -> {
                        if (p.direction() == Direction.LOWER) {
                            yield Math.min(value, p.start() - step);
                        }

                        double full = Math.max(value, p.start() + step);
                        yield p.upperFull() == null ? full : Math.min(full, p.upperFull());
                    }
                    case UPPER -> Math.max(p.full(), Math.min(value, p.end() - step));
                    case END -> Math.max(value, p.upperFull() + step);
                };
            }

            String format(double amount) {

                double value = constrained(amount);
                if (field == Field.WEIGHT) {
                    return String.format(Locale.ROOT, "%.2f", value);
                }

                return switch (signal) {
                    case LOCAL_SLOPE, BROAD_SLOPE -> String.format(Locale.ROOT, "%.2f\u00b0", value);
                    case RIVER_INFLUENCE, VALLEY_INFLUENCE, LAKE_INFLUENCE -> percent(value * 100);
                    case ELEVATION -> String.format(Locale.ROOT, "%.0f blocks", value);
                    case SHELTER, ENCLOSURE -> String.format(Locale.ROOT, "%.2f blocks", value);
                };
            }

            void set(double amount) {

                var c = current();
                var p = c.preference();
                double value = constrained(amount);
                if (field == Field.MIN || field == Field.MAX) {
                    Double min = c.minimum();
                    Double max = c.maximum();
                    if (field == Field.MIN) {
                        min = value;
                    }
                    else {
                        max = value;
                    }

                    update(new Condition(min, max, c.relativeToSea(), p));
                    return;
                }

                var next = new Preference(p.direction(), field == Field.START ? value : p.start(),
                    field == Field.FULL ? value : p.full(),
                    field == Field.UPPER ? Double.valueOf(value) : p.upperFull(),
                    field == Field.END ? Double.valueOf(value) : p.end(), field == Field.WEIGHT ? value : p.weight());
                update(new Condition(c.minimum(), c.maximum(), c.relativeToSea(), next));
            }
        }
    }
}
