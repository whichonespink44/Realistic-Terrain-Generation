package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.Locale;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowSettings;

final class PowderSnowBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipes;

    PowderSnowBrushEditor(RecipeEditorView view, RecipeEditor recipes) {

        this.view = view;
        this.recipes = recipes;
    }

    void build(Brush brush) {

        var settings = brush.settings(PowderSnowSettings.class);
        view.note("Powder snow pockets retain a full solid ground cap, with solid sides and support beneath.");
        view.note("Only natural soil, solid snow and base stone are replaced. Plants, fluids and exposed cliff edges "
            + "are preserved. Place before other decoration.");
        view.number("Attempts / chunk", brush.attempts(), 0, 8,
            "Candidate deposits; unsuitable columns are skipped.", this::attempts, PowderSnowBrushEditor::decimal,
            this::resetAttempts);
        view.number("Maximum radius", settings.radius(), 1, 4,
            "Each deposit chooses a radius from one block to this limit.", this::radius,
            PowderSnowBrushEditor::integer, this::resetRadius);
        view.number("Maximum depth", settings.depth(), 1, 3,
            "Powder snow blocks below the solid ground cap.", this::depth,
            PowderSnowBrushEditor::integer, this::resetDepth);
    }

    private PowderSnowSettings settings() {

        return recipes.brush().settings(PowderSnowSettings.class);
    }

    private void save(PowderSnowSettings value) {

        recipes.brush(recipes.brush().withSettings(value));
    }

    private void attempts(double value) {

        var brush = recipes.brush();
        recipes.brush(brush.distribution(new BrushDistribution(value, brush.patchScale(), brush.patchStrength())));
    }

    private void radius(double value) {

        var settings = settings();
        save(new PowderSnowSettings((int) Math.round(value), settings.depth()));
    }

    private void depth(double value) {

        var settings = settings();
        save(new PowderSnowSettings(settings.radius(), (int) Math.round(value)));
    }

    private void resetAttempts() {

        attempts(.5);
    }

    private void resetRadius() {

        radius(2);
    }

    private void resetDepth() {

        depth(1);
    }

    private static String integer(double value) {

        return Long.toString(Math.round(value));
    }

    private static String decimal(double value) {

        return String.format(Locale.ROOT, "%.2f", value);
    }
}
