package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;

/**
 * Edits iceberg dimensions, regional placement and the three shading materials.
 *
 * <p>Icebergs use site occupancy and spacing rather than ordinary attempts per chunk.
 * RecipeEditor supplies the current brush and accepts changes to its typed settings.</p>
 *
 * <p>Material search text is shared with other brush families. The selected shading slot stays
 * here until a material is chosen, the picker is closed or the brush context changes.</p>
 */
final class IcebergBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final BrushMaterialPickerState materialPicker;
    private IcebergMaterialEdit icebergMaterial;
    private String materialSlot = "settings";

    IcebergBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor, BrushMaterialPickerState materialPicker) {

        this.view = view;
        this.recipeEditor = recipeEditor;
        this.materialPicker = materialPicker;
    }

    void resetSelection() {

        icebergMaterial = null;
        materialSlot = "settings";
    }

    String route() {

        return materialSlot;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    void build(Brush b) {

        var s = b.settings(IcebergSettings.class);
        if (icebergMaterial != null) {
            view.row("< Iceberg settings", () -> {
                view.remember();
                resetSelection();
                view.rebuildEditor();
            });
            var search = view.textInput("Search blocks", materialPicker.search, 128, null, v -> materialPicker.search = v);
            view.row("Search blocks", view::rebuildEditor);
            String query = materialPicker.search.trim().toLowerCase(Locale.ROOT);
            for (var block : BuiltInRegistries.BLOCK) {
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                if (!id.contains(query) && !block.getName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }

                view.row(block.getName().getString() + " (" + id + ")", () -> {
                    view.remember();
                    var q = brush();
                    brush(q.withSettings(icebergMaterial.apply(q.settings(IcebergSettings.class), id)));
                    resetSelection();
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.note(
            "Ice mountains have a fixed five-block submerged base. Minimum ocean depth excludes shallow water. Large regional icebergs; each chunk builds its own section. Use matching settings in both frozen oceans for seamless shared formations. Land and structures are preserved. Ordinary ice can melt normally.");
        view.note(
            "Regional frequency is controlled by Site occupancy and Spacing below; attempts/chunk is not used for this brush.");
        view.number("Patch scale", b.patchScale(), 8, 512, "Wavelength of the shared distribution filter.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), v, q.patchStrength())));
        }, v -> "" + Math.round(v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), 256, q.patchStrength())));
        });
        view.number("Patch strength", b.patchStrength(), 0, 1,
            "Zero gives uniform attempts; higher values create loose groups.", v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), v)));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), .15)));
            });
        icebergNumber("Minimum height above water", IcebergSettings::minHeight, s.minHeight(), 4, 96, 32,
            "Nominal shape bounds; taper and available water depth affect final dimensions.", true);
        icebergNumber("Maximum height above water", IcebergSettings::maxHeight, s.maxHeight(), 4, 96, 72,
            "Nominal shape bounds; taper and available water depth affect final dimensions.", true);
        icebergNumber("Minimum width", IcebergSettings::minWidth, s.minWidth(), 12, 192, 72,
            "Nominal shape bounds; taper and available water depth affect final dimensions.", true);
        icebergNumber("Maximum width", IcebergSettings::maxWidth, s.maxWidth(), 12, 192, 144,
            "Nominal shape bounds; taper and available water depth affect final dimensions.", true);
        icebergNumber("Spacing between full-size footprints", IcebergSettings::spacing, s.spacing(), 0, 128, 48,
            "Bounded iceberg shape control.", true);
        icebergNumber("Split crest chance", IcebergSettings::splitChance, s.splitChance(), 0, 1, .4,
            "Bounded iceberg shape control.", false);
        icebergNumber("Edge roughness", IcebergSettings::roughness, s.roughness(), 0, 1, .45,
            "Bounded iceberg shape control.", false);
        icebergNumber("Ordinary ice accent coverage", IcebergSettings::detailCoverage, s.detailCoverage(), 0, 1,
            .035, "Bounded iceberg shape control.", false);
        icebergNumber("Blue ice shading", IcebergSettings::shading, s.shading(), 0, 1, .45,
            "Bounded iceberg shape control.", false);
        icebergNumber("Site occupancy", IcebergSettings::siteChance, s.siteChance(), 0, 1, .65,
            "Bounded iceberg shape control.", false);
        icebergNumber("Minimum ocean depth", IcebergSettings::minOceanDepth, s.minOceanDepth(), 6, 48, 12,
            "Bounded iceberg shape control.", true);

        icebergMaterialRow("Main ice", s.body(), IcebergSettings::body);
        icebergMaterialRow("Shaded ice", s.accent(), IcebergSettings::accent);
        icebergMaterialRow("Fine accent ice", s.detail(), IcebergSettings::detail);
    }

    @FunctionalInterface
    private interface IcebergMaterialEdit {

        IcebergSettings apply(IcebergSettings settings, String id);
    }

    private void icebergMaterialRow(String label, String id, IcebergMaterialEdit edit) {

        view.row(label + ": " + id, () -> {
            view.remember();
            icebergMaterial = edit;
            materialSlot = label;
            materialPicker.search = "";
            view.rebuildEditor();
        });
    }

    @FunctionalInterface
    private interface IcebergEdit {

        IcebergSettings apply(IcebergSettings settings, double value);
    }

    private void icebergNumber(String label, IcebergEdit edit, double value, double min, double max, double reset,
                               String help, boolean wholeNumber) {

        view.number(label, value, min, max, help, v -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(IcebergSettings.class), v)));
        }, v -> wholeNumber ? "" + Math.round(v) : String.format(Locale.ROOT, "%.2f", v), () -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(IcebergSettings.class), reset)));
        });
    }

}
