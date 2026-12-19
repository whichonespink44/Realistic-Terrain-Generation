package com.whichonespink.rtg.workbench.editor.surface;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.whichonespink.rtg.surface.TerrainConditions;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrestrialSurface.Snow;
import com.whichonespink.rtg.surface.SnowLineSettings;

final class SnowCoverEditor {

    private final VariantSurfaceEditor variants;
    private final SurfaceEditorView view;
    private final Supplier<Snow> read;
    private final Consumer<Snow> save;
    private final MixTerrainEditor terrain;

    SnowCoverEditor(VariantSurfaceEditor variants, SurfaceEditorView view, Supplier<Snow> read, Consumer<Snow> save) {

        this.variants = variants;
        this.view = view;
        this.read = read;
        this.save = save;
        terrain = new MixTerrainEditor(view, this::conditions, this::saveConditions);
    }

    void reset() {

        terrain.reset();
    }

    private TerrainConditions conditions() {

        return read.get().terrain();
    }

    private void saveConditions(TerrainConditions settings) {

        save.accept(read.get().terrain(settings));
    }

    void build() {

        Snow s = read.get();
        var line = s.line();
        view.heading("Snow cover");
        variants.scalar("features.treatment.snow.line.enabled");
        view.row("Snow cover: " + (line.enabled() ? "ON" : "OFF"), this::toggle);
        if (!line.enabled()) {
            return;
        }

        view.note("Snow blocks take priority over cover, rock and strata. Stepped snow and snow layers are separate.");
        variants.scalar("features.treatment.snow.climate");
        view.row("Snowline: " + (s.climate() ? "Climate-driven" : "Fixed"), this::mode);
        if (s.climate()) {
            slider(Field.COLD, "Cold snowline", -64, 512, "Absolute Y in cold regions.");
            slider(Field.WARM, "Warm snowline", -64, 512, "Absolute Y in warm regions.");
            slider(Field.LOWER, "Cold temperature", -2, 2, "Use the cold snowline at or below this temperature.");
            slider(Field.UPPER, "Warm temperature", -2, 2, "Use the warm snowline at or above this temperature.");
        }
        else {
            variants.scalar("features.treatment.snow.relative");
            view.row("Height: " + (s.relative() ? "Relative to sea level" : "Absolute Y"), this::reference);
            slider(Field.HEIGHT, "Snowline", -4096, 4096, "Lowest eligible height before edge variation.");
        }

        slider(Field.EDGE, "Snowline variation", 0, 64, "Vertical variation in blocks.");
        slider(Field.DEPTH, "Snow depth", 1, 6, "Total number of snow blocks including the top.");
        slider(Field.MAXIMUM, "Maximum slope (degrees)", 0, 85, "Snow includes slopes at the limit.");
        slider(Field.VARIATION, "Slope variation (degrees)", 0, 85, "Coherent variation either side of the limit.");
        if (s.variation() > 0) {
            slider(Field.SCALE, "Slope variation scale", 2, 256, "Scale of the variation in blocks.");
        }

        if (variants.editable("features.treatment.snow.terrain", "snow terrain conditions")) {
            terrain.build();
        }
        else {
            view.note("Inherited distribution / " + s.terrain().distribution());
        }

        if (s.terrain().distribution() != Distribution.TERRAIN) {
            slider(Field.COVERAGE, "Coverage (%)", 0, 100, "Approximate coverage of eligible ground.");
            if (s.coverage() > 0 && s.coverage() < 1) {
                slider(Field.PATCH, "Patch scale", 4, 256, "Size of the main pattern in blocks.");
                slider(Field.DETAIL, "Detail scale", 2, 64, "Size of smaller features in blocks.");
                slider(Field.STRENGTH, "Detail strength (%)", 0, 100, "Amount of fine detail.");
            }
        }
    }

    private void toggle() {

        var s = read.get();
        var l = s.line();
        save.accept(s.line(new SnowLineSettings(!l.enabled(), l.coldSnowline(), l.warmSnowline(), l.coldTemperature(),
            l.warmTemperature(), l.maximumSlope(), l.edgeVariation(), l.depth())));
        view.rebuildEditor();
    }

    private void mode() {

        var s = read.get();
        update(!s.climate(), s.relative());
    }

    private void reference() {

        var s = read.get();
        update(s.climate(), !s.relative());
    }

    private void update(boolean climate, boolean relative) {

        var s = read.get();
        save.accept(new Snow(climate, relative, s.height(), s.line(), s.variation(), s.scale(), s.coverage(),
            s.patchScale(), s.detailScale(), s.detailStrength(), s.terrain()));
        view.rebuildEditor();
    }

    private void slider(Field field, String title, double min, double max, String help) {

        variants.scalar("features.treatment.snow." + field.key());
        var control = new Slider(field);
        view.number(title, field.value(read.get()), min, max, help, control::change, control::format, control::reset);
    }

    private enum Field {

        COLD, WARM, LOWER, UPPER, HEIGHT, EDGE, DEPTH, MAXIMUM, VARIATION, SCALE, COVERAGE, PATCH, DETAIL, STRENGTH;

        String key() {

            return switch (this) {
                case COLD -> "line.coldSnowline";
                case WARM -> "line.warmSnowline";
                case LOWER -> "line.coldTemperature";
                case UPPER -> "line.warmTemperature";
                case EDGE -> "line.edgeVariation";
                case DEPTH -> "line.depth";
                case MAXIMUM -> "line.maximumSlope";
                case HEIGHT -> "height";
                case VARIATION -> "variation";
                case SCALE -> "scale";
                case COVERAGE -> "coverage";
                case PATCH -> "patchScale";
                case DETAIL -> "detailScale";
                case STRENGTH -> "detailStrength";
            };
        }

        double value(Snow s) {

            var l = s.line();
            return switch (this) {
                case COLD -> l.coldSnowline();
                case WARM -> l.warmSnowline();
                case LOWER -> l.coldTemperature();
                case UPPER -> l.warmTemperature();
                case EDGE -> l.edgeVariation();
                case DEPTH -> l.depth();
                case MAXIMUM -> l.maximumSlope();
                case HEIGHT -> s.height();
                case VARIATION -> s.variation();
                case SCALE -> s.scale();
                case COVERAGE -> s.coverage() * 100;
                case PATCH -> s.patchScale();
                case DETAIL -> s.detailScale();
                case STRENGTH -> s.detailStrength() * 100;
            };
        }
    }

    private final class Slider {

        private final Field field;

        Slider(Field field) {

            this.field = field;
        }

        String format(double value) {

            if (field == Field.DEPTH || field == Field.HEIGHT) {
                return Long.toString(Math.round(value));
            }

            return String.format(Locale.ROOT, "%.2f", value);
        }

        void reset() {

            change(field.value(Snow.defaults()));
            view.rebuildEditor();
        }

        void change(double value) {

            var s = read.get();
            var l = s.line();
            var line = new SnowLineSettings(l.enabled(),
                field == Field.COLD ? Math.min(value, l.warmSnowline()) : l.coldSnowline(),
                field == Field.WARM ? Math.max(value, l.coldSnowline()) : l.warmSnowline(),
                field == Field.LOWER ? Math.min(value, l.warmTemperature() - .01) : l.coldTemperature(),
                field == Field.UPPER ? Math.max(value, l.coldTemperature() + .01) : l.warmTemperature(),
                field == Field.MAXIMUM ? value : l.maximumSlope(),
                field == Field.EDGE ? value : l.edgeVariation(),
                field == Field.DEPTH ? (int) Math.round(value) : l.depth());
            var next = new Snow(s.climate(), s.relative(),
                field == Field.HEIGHT ? (int) Math.round(value) : s.height(), line,
                field == Field.VARIATION ? value : s.variation(),
                field == Field.SCALE ? value : s.scale(),
                field == Field.COVERAGE ? value / 100 : s.coverage(),
                field == Field.PATCH ? value : s.patchScale(),
                field == Field.DETAIL ? value : s.detailScale(),
                field == Field.STRENGTH ? value / 100 : s.detailStrength(), s.terrain());
            save.accept(next);
            if ((next.variation() > 0) != (s.variation() > 0)
                || partial(next) != partial(s)) {
                view.rebuildEditor();
            }
        }

        private boolean partial(Snow snow) {

            return snow.coverage() > 0 && snow.coverage() < 1;
        }
    }
}
