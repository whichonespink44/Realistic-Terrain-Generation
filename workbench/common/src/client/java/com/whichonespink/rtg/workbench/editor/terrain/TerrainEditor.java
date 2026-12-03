package com.whichonespink.rtg.workbench.editor.terrain;

import java.util.Locale;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Builds terrain and simplex-noise controls against the shared authoring draft.
 *
 * <p>WorkbenchTerrainControls supplies terrain labels, ranges and value updates. This editor also
 * owns the selected simplex family and its presets. Callbacks retain unrelated draft settings when
 * replacing the edited terrain or noise values.</p>
 *
 * <p>Preview navigation goes through the screen. This editor doesn't sample or generate terrain.</p>
 */
public final class TerrainEditor {

    private final WorkbenchEditingSession session;
    private final TerrainEditorView view;
    private SimplexTuning.Family simplexFamily;
    private final UndergroundRiverEditor underground;
    private boolean editingUnderground;

    public TerrainEditor(WorkbenchEditingSession session, TerrainEditorView view) {

        this.session = session;
        this.view = view;
        underground = new UndergroundRiverEditor(session, view);
    }

    public SimplexTuning.Family selectedFamily() {

        return simplexFamily;
    }

    public String paletteRoute() {

        return editingUnderground + "/" + underground.route();
    }

    public void resetNavigation() {

        editingUnderground = false;
        underground.resetNavigation();
    }

    private void closeCliffPalettes() {

        view.remember();
        resetNavigation();
        view.rebuildEditor();
    }

    private void openUnderground() {

        view.remember();
        editingUnderground = true;
        view.rebuildEditor();
    }

    public void build() {

        if (editingUnderground) {
            view.row("< Terrain", this::closeCliffPalettes);
            underground.build();
            return;
        }

        view.heading("Global terrain");
        view.note("Shared terrain shapes across all biomes. Surface painting is separate from height.");
        view.row("Open 3D terrain preview", view::openTerrainPreview);
        view.row("OpenSimplex2S profile settings", () -> view.select(WorkbenchSection.SIMPLEX));
        view.note("Terrain profiles share the controls below. OpenSimplex has independent relief controls when enabled.");
        for (int i = 0; i < WorkbenchTerrainControls.controlCount(session.draft()); i++) {
            int index = WorkbenchTerrainControls.controlIndex(session.draft(), i);
            view.number(WorkbenchTerrainControls.label(index), WorkbenchTerrainControls.value(session.draft(), index),
                WorkbenchTerrainControls.minimum(index), WorkbenchTerrainControls.maximum(index),
                WorkbenchTerrainControls.help(index), v -> session.edit(WorkbenchTerrainControls.edit(session.draft(), index, v)),
                v -> String.format(Locale.ROOT, "%.2f", v),
                () -> session.edit(WorkbenchTerrainControls.edit(session.draft(), index,
                    WorkbenchTerrainControls.value(GenerationSettings.defaults(), index))));
        }

        view.row("Underground rivers", this::openUnderground);
        buildCliffs();
    }

    private void buildCliffs() {

        if (!session.draft().complete()) {
            return;
        }

        var cliffs = session.draft().coast().cliffs();
        view.heading("Coastal cliffs");
        view.note("Target heights above sea level. Apply and regenerate to see changes. Cliff locations stay the same.");
        view.number("Minimum cliff height", cliffs.minimum(), 0, 64,
            "Lowest target ledge. Raising this above the maximum also raises the maximum.", this::changeCliffMinimum,
            TerrainEditor::formatCliffHeight, this::resetCliffMinimum);
        view.number("Maximum cliff height", cliffs.maximum(), 0, 64,
            "Highest target ledge. Lowering this below the minimum also lowers the minimum.", this::changeCliffMaximum,
            TerrainEditor::formatCliffHeight, this::resetCliffMaximum);
    }

    private static String formatCliffHeight(double value) {

        return String.format(Locale.ROOT, "%.1f blocks", value);
    }

    private void changeCliffMinimum(double value) {

        var cliffs = session.draft().coast().cliffs();
        updateCliffs(new GenerationSettings.CliffHeights(value, Math.max(value, cliffs.maximum()), cliffs.surfaces()));
        if (value > cliffs.maximum()) {
            view.rebuildEditor();
        }
    }

    private void changeCliffMaximum(double value) {

        var cliffs = session.draft().coast().cliffs();
        updateCliffs(new GenerationSettings.CliffHeights(Math.min(value, cliffs.minimum()), value, cliffs.surfaces()));
        if (value < cliffs.minimum()) {
            view.rebuildEditor();
        }
    }

    private void resetCliffMinimum() {

        changeCliffMinimum(GenerationSettings.CliffHeights.defaults().minimum());
    }

    private void resetCliffMaximum() {

        changeCliffMaximum(GenerationSettings.CliffHeights.defaults().maximum());
    }

    private void updateCliffs(GenerationSettings.CliffHeights cliffs) {

        session.edit(session.draft().withCoast(session.draft().coast().withCliffs(cliffs)));
    }

    public void buildSimplex() {

        view.heading("OpenSimplex2S terrain shapes");
        if (!session.draft().complete()) {
            view.note("Inactive: select the Complete terrain preset in Tools first.");
        }

        if (simplexFamily == null) {
            view.row("Arid region experiment: " + (session.draft().simplex().aridRegions() ? "ON" : "OFF"), () -> {
                session.edit(session.draft().withSimplex(session.draft().simplex().withAridRegions(!session.draft().simplex().aridRegions())));
                view.rebuildEditor();
            });
            view.note("Arid experiment: coordinated low desert dunes and higher mesas. OFF restores previous geography.");
            view.note(
                "Independent shapes for all twelve surface families. Climate, placement masks and caves retain their existing noise.");
            view.row("Load recommended settings (all 12 profiles)", () -> {
                session.edit(session.draft().withSimplex(SimplexTuning.recommended().withAridRegions(session.draft().simplex().aridRegions())));
                view.rebuildEditor();
            });
            view.row("Use baseline for all profiles", () -> {
                session.edit(session.draft().withSimplex(session.draft().simplex().disabled().withAridRegions(false)));
                view.rebuildEditor();
            });
            view.row("Open 3D terrain preview", view::openTerrainPreview);
            view.note(session.draft().simplex().enabledCount() + " / 12 profiles enabled. Select a profile to configure it.");
            for (var family : SimplexTuning.Family.values()) {
                var shape = session.draft().simplex().shape(family);
                view.row(family.label + " [" + (shape.strength() > 0 ? "ON" : "baseline") + "]", () -> {
                    view.remember();
                    simplexFamily = family;
                    view.rebuildEditor();
                });
            }

            return;
        }

        var family = simplexFamily;
        var shape = session.draft().simplex().shape(family);
        view.row("< All terrain profiles", () -> {
            view.remember();
            simplexFamily = null;
            view.rebuildEditor();
        });
        view.heading(family.label);
        if (session.draft().simplex().aridRegions() && family == SimplexTuning.Family.ARID) {
            view.note("Restored first-pass sandy hills. Scale controls broad ridge spacing; Relief scales height variation above Y76. Rivers/coasts blend afterward.");
        }
        else {
            view.note(family.help);
        }

        if (session.draft().simplex().aridRegions() && (family == SimplexTuning.Family.ARID || family == SimplexTuning.Family.PLATEAUS)) {
            view.note(
                "Arid experiment overrides Blend: Scale/Relief shape dunes or mesas; disable the experiment to restore baseline blending.");
        }

        view.row(shape.strength() > 0 ? "Use baseline for this profile" : "Enable OpenSimplex for this profile", () -> {
            session.edit(session.draft().withSimplex(session.draft().simplex().with(family,
                session.draft().simplex().shape(family).with(0, session.draft().simplex().shape(family).strength() > 0 ? 0 : 1))));
            view.rebuildEditor();
        });
        view.row("Restore recommended profile settings", () -> {
            session.edit(session.draft().withSimplex(session.draft().simplex().with(family, family.recommended())));
            view.rebuildEditor();
        });
        String[] names = {"Blend", "Scale", "Relief", "Octaves"};
        String[] help = {"0 uses the original recipe; 1 uses OpenSimplex. Intermediate values blend the shapes.", "Horizontal noise scale in blocks; larger values stretch shapes. Not an exact feature diameter.", "Height variation of the profile before regional blending and density detail. See the profile description for its centre and limits.", "Additional noise layers add finer detail, each with doubled frequency and halved amplitude."};
        if (session.draft().simplex().aridRegions() && family == SimplexTuning.Family.ARID) {
            help[2] = "12 restores first-pass relief; 0 removes variation above base Y76. Later region/river/coast blending still applies.";
            help[3] = "Additional fine noise layers use decreasing amplitudes; the main smooth ridge and broad noise remain present.";
        }

        double[] mins = {0, 16, 0, 1}, maxs = {1, 4096, family.maxRelief, 6};
        for (int i = 0; i < 4; i++) {
            int index = i;
            view.number(names[i], shape.value(i), mins[i], maxs[i], help[i],
                v -> session.edit(
                    session.draft().withSimplex(session.draft().simplex().with(family, session.draft().simplex().shape(family).with(index, v)))),
                v -> index == 3 ? Integer.toString((int) Math.round(v)) : String.format(Locale.ROOT, "%.2f", v),
                () -> session.edit(session.draft().withSimplex(session.draft().simplex().with(family,
                    session.draft().simplex().shape(family).with(index, family.recommended().value(index))))));
        }

        view.row("Open 3D terrain preview", view::openTerrainPreview);
        view.note("Apply & Reopen regenerates the test world. Profile boundaries remain smoothly blended.");
    }

}
