package com.whichonespink.rtg.workbench.editor;

import java.util.Locale;

import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.workbench.editor.terrain.WorkbenchTerrainControls;

/**
 * Builds world-layout controls and owns the single-biome world picker.
 *
 * <p>Changes replace world settings in the shared draft. The picker changes the biome used for
 * world generation, unlike the screen's biome selector, which only chooses what to edit.
 * Applied values come from the session's world snapshot and aren't changed by saving a draft.</p>
 */
final class WorldEditor {

    private final WorkbenchEditingSession session;
    private final WorkbenchEditorView view;
    private boolean worldPicker;

    WorldEditor(WorkbenchEditingSession session, WorkbenchEditorView view) {

        this.session = session;
        this.view = view;
    }

    boolean pickingBiome() {

        return worldPicker;
    }

    void closePicker() {

        worldPicker = false;
    }

    void build() {

        view.heading("World testing mode");
        view.row("Pre-generate chunks...", view::openPregeneration);
        if (worldPicker) {
            view.row("< World", () -> {
                worldPicker = false;
                view.rebuildEditor();
            });
            view.note("Select the biome to generate everywhere. RTG terrain continues to vary normally.");
            for (String id : BiomeRelationships.defaults().group("catalogue").stream().sorted().toList()) {
                view.row(WorkbenchScreen.name(id), () -> {
                    session.edit(session.draft().withWorld(
                        new WorldLayoutSettings(true, id, session.draft().world().climateBreadth(), session.draft().world().landBias(),
                            session.draft().world().continentalBreadth(), session.draft().world().riverSpread(),
                            session.draft().world().organisedLand(), session.draft().world().undergroundRivers())));
                    view.worldBiomeSelected(id);
                    worldPicker = false;
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.row((session.draft().world().singleBiome() ? "" : "[Selected] ") + "Normal RTG world", () -> {
            session.edit(session.draft().withWorld(
                new WorldLayoutSettings(false, session.draft().world().biome(), session.draft().world().climateBreadth(), session.draft().world().landBias(),
                    session.draft().world().continentalBreadth(), session.draft().world().riverSpread(), session.draft().world().organisedLand(), session.draft().world().undergroundRivers())));
            view.rebuildEditor();
        });
        view.row((session.draft().world().singleBiome() ? "[Selected] " : "") + "Single-biome RTG world", () -> {
            worldPicker = true;
            view.rebuildEditor();
        });
        if (session.draft().world().singleBiome()) {
            view.row("Test biome: " + WorkbenchScreen.name(session.draft().world().biome()), () -> {
                worldPicker = true;
                view.rebuildEditor();
            });
        }

        view.note(
            "Apply & Reopen regenerates all Overworld chunks with this mode. The seed and terrain settings are preserved.");
        view.note(
            "Single-biome mode includes oceans and underground areas. Decorations still require suitable ground. The top biome dropdown edits settings; it does not change the test biome.");
        view.heading("Climate scale experiment");
        view.number("Climate / region breadth", session.draft().world().climateBreadth(), .5, 4,
            "Complete RTG only. Larger values broaden temperature, humidity and terrain regions. Oceans, rivers and profile shapes keep their scale. Landmarks can move; no minimum biome size guarantee.",
            v -> session.edit(session.draft().withWorld(session.draft().world().withClimateBreadth(v))),
            v -> String.format(Locale.ROOT, "%.2fx", v),
            () -> session.edit(session.draft().withWorld(session.draft().world().withClimateBreadth(1))));
        view.row("Load 2x climate experiment", () -> {
            session.edit(session.draft().withWorld(session.draft().world().withClimateBreadth(2)));
            view.rebuildEditor();
        });
        view.note("Applied climate breadth: " + String.format(Locale.ROOT, "%.2fx",
            session.applied().world().climateBreadth()) + ". Use Normal RTG world to compare biome sizes.");
        view.heading("Land and ocean organisation");
        view.row("Organised landmasses: " + (session.draft().world().organisedLand() ? "ON" : "OFF"), () -> {
            session.edit(session.draft().withWorld(session.draft().world().withOrganisedLand(!session.draft().world().organisedLand())));
            view.rebuildEditor();
        });
        view.note(
            "One authored comparison: broad land/ocean regions with smaller coastal detail. Keeps other settings; for this pass use climate breadth 1 and geography adjustments 0. Apply & Reopen, then regenerate the map. OFF restores the previous continentalness recipe.");
        view.heading("Continentalness scale experiment");
        view.number("Continentalness spread", session.draft().world().continentalAdjustment(), -20, 20,
            "0 = original. Negative = smaller land/ocean regions; positive = broader regions. -20 = 0.25x, +20 = 4x. Does not deliberately change land/water balance. Climate and river scales stay independent.",
            v -> session.edit(session.draft().withWorld(session.draft().world().withContinentalBreadth(WorldLayoutSettings.breadth(v)))),
            v -> String.format(Locale.ROOT, "%+.2f (%.2fx)", v, WorldLayoutSettings.breadth(v)),
            () -> session.edit(session.draft().withWorld(session.draft().world().withContinentalBreadth(1))));
        view.row("Load continentalness +10 (2x)", () -> {
            session.edit(session.draft().withWorld(session.draft().world().withContinentalBreadth(2)));
            view.rebuildEditor();
        });
        view.note("Applied continentalness breadth: " + String.format(Locale.ROOT, "%.2fx",
            session.applied().world().continentalBreadth()) + ". Landward bias is preserved; set it to zero for a scale-only comparison.");
        view.heading("Land / ocean balance experiment");
        view.number("Landward adjustment", session.draft().world().landAdjustment(), -20, 20,
            "0 = original. Negative favours oceans; positive favours land. Each step offsets continentalness by 0.03. Extremes may be mostly ocean or land. Does not change noise frequency.",
            v -> session.edit(session.draft().withWorld(session.draft().world().withLandBias(v * .03))),
            v -> String.format(Locale.ROOT, "%+.2f", v),
            () -> session.edit(session.draft().withWorld(session.draft().world().withLandBias(0))));
        view.row("Load landward +3.33 (bias +0.10)", () -> {
            session.edit(session.draft().withWorld(session.draft().world().withLandBias(.10)));
            view.rebuildEditor();
        });
        view.note("Applied landward bias: " + String.format(Locale.ROOT, "%+.2f",
            session.applied().world().landBias()) + ". Apply & Reopen before generating a comparison map.");
        view.heading("Ocean depth experiment");
        view.number("Ocean basin depth change", session.draft().oceanDepthAdjustment(), -20, 60,
            "Blocks relative to the original basin height Y30. Positive = deeper; negative = shallower. Sea level stays Y63. Local seabed relief remains; very deep settings may reach the existing Y-48 profile limit.",
            v -> session.edit(session.draft().withOceanDepthAdjustment(v)),
            v -> String.format(Locale.ROOT, "%+.1f blocks (Y%.1f)", v, 30 - v),
            () -> session.edit(session.draft().withOceanDepthAdjustment(0)));
        view.number("Ocean shelf depth change", session.draft().shelfDepthAdjustment(), -8, 40,
            "Blocks relative to the original shelf height Y54. Positive = deeper; negative = shallower. Lower shelves can move coasts, steepen underwater approaches and change ocean biome variants. This is a nominal height, not exact water depth.",
            v -> session.edit(session.draft().withShelfDepthAdjustment(v)),
            v -> String.format(Locale.ROOT, "%+.1f blocks (Y%.1f)", v, 54 - v),
            () -> session.edit(session.draft().withShelfDepthAdjustment(0)));
        view.row("Load deeper oceans (+15 basin / +8 shelf)", () -> {
            session.edit(session.draft().withOceanDepthAdjustment(15).withShelfDepthAdjustment(8));
            view.rebuildEditor();
        });
        view.note("Applied basin / shelf depth changes: " + String.format(Locale.ROOT, "%+.1f / %+.1f blocks",
            session.applied().oceanDepthAdjustment(),
            session.applied().shelfDepthAdjustment()) + ". Apply & Reopen to regenerate. Same settings as the height controls in Terrain.");
        view.heading("River corridor spread experiment");
        view.row("Load river spacing pass", () -> {
            session.edit(session.draft().withWorld(WorkbenchTerrainControls.riverSpacingPreset(session.draft().world())));
            view.rebuildEditor();
        });
        view.note(
            "Authored pass: wider spacing between river corridors, with approximate channel-width compensation. Keeps accepted landmasses, climate, ocean depth and biome rules. Existing river locations move.");
        view.number("River corridor spread", session.draft().world().riverSpread(), -20, 20,
            "0 = original. Negative brings corridors closer; positive spreads them apart. -20 = 0.25x, +20 = 4x spacing. Width compensation is approximate; river mouths and valley shapes move. Mountain noise stays unchanged.",
            v -> session.edit(session.draft().withWorld(session.draft().world().withRiverSpread(v))),
            v -> String.format(Locale.ROOT, "%+.2f (%.2fx)", v, WorldLayoutSettings.breadth(v)),
            () -> session.edit(session.draft().withWorld(session.draft().world().withRiverSpread(0))));
        view.note("Applied river spread: " + String.format(Locale.ROOT, "%+.2f",
            session.applied().world().riverSpread()) + ". Zero each adjustment to restore the pre-experiment geography (climate breadth is separate).");
        String appliedWorld;
        if (session.applied().world().singleBiome()) {
            appliedWorld = "Single biome / " + WorkbenchScreen.name(session.applied().world().biome());
        }
        else {
            appliedWorld = "Normal RTG world";
        }

        view.note("Applied: " + appliedWorld);
    }

}
