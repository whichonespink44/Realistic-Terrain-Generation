package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Cover;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Heights;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Layer;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Strata;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;

/**
 * Edits biome cover and beds without duplicating the normal top, filler or mix palette.
 */
public final class BiomeSurfaceEditor {

    private final SurfaceTarget target;
    private final VariantSurfaceEditor variants;
    private final SurfaceEditorView view;
    private boolean editingStrata;
    private String pending;
    private boolean copying;
    private int picking = -1;
    private String search = "";

    BiomeSurfaceEditor(SurfaceTarget target, VariantSurfaceEditor variants, SurfaceEditorView view) {

        this.target = target;
        this.variants = variants;
        this.view = view;
    }

    public void reset() {

        editingStrata = false;
        pending = null;
        copying = false;
        picking = -1;
        search = "";
    }

    public String route() {

        return editingStrata + "/" + copying + "/" + picking;
    }

    private String biome() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    private BiomeSurfaceSettings current() {

        return target.book().features(biome());
    }

    private void save(BiomeSurfaceSettings value) {

        target.save(target.book().features(biome(), value));
    }

    public void build() {

        var features = current();
        view.heading("Slope cover");
        variants.scalar("features.cover.enabled");
        view.row("Slope cover: " + (features.cover().enabled() ? "ON" : "OFF"), this::toggleCover);
        if (features.cover().enabled()) {
            variants.scalar("features.cover.threshold");
            var threshold = new NumberControl(0);
            view.number("Top / filler slope threshold (degrees)", features.cover().angular().threshold(), 0, 90,
                "At or above this angle the normal top, filler and surface mixes stop, exposing stone or strata.",
                threshold::change, BiomeSurfaceEditor::decimal, threshold::reset);
            variants.scalar("features.cover.variation");
            var variation = new NumberControl(1);
            view.number("Slope edge variation (degrees)", features.cover().angular().variation(), 0, 90,
                "Zero gives a strict cutoff. Higher values soften the edge with small variations.",
                variation::change, BiomeSurfaceEditor::decimal, variation::reset);
            heightControls(false);
            view.note(
                "Outside this height range, normal surface cover and mixes continue. Coastal cliffs remain separate.");
        }

        view.heading("Strata");
        if (!variants.editable("features.strata", "strata")) {
            view.note("Inherited strata / " + (features.strata().enabled() ? "On" : "Off")
                + " / " + features.strata().layers().size() + " layers");
            return;
        }

        view.row("Strata: " + (features.strata().enabled() ? "ON" : "OFF"), this::toggleStrata);
        if (features.strata().enabled()) {
            view.row("Configure strata layers and height", this::openStrata);
            view.note("Normal top, filler and mixes cover the beds unless slope cover exposes them.");
        }
    }

    private void toggleCover() {

        var c = current().cover();
        save(current().cover(new Cover(!c.enabled(), c.threshold(), c.variation(), c.heights(), c.degrees())));
        view.rebuildEditor();
    }

    private void toggleStrata() {

        var s = current().strata();
        save(current().strata(new Strata(!s.enabled(), s.layers(), s.strength(), s.scale(), s.heights())));
        view.rebuildEditor();
    }

    private void openStrata() {

        editingStrata = true;
        view.rebuildEditor();
    }

    private void close() {

        reset();
        view.rebuildEditor();
    }

    private void closePicker() {

        picking = -1;
        pending = null;
        copying = false;
        search = "";
        view.rebuildEditor();
    }

    private void copy() {

        copying = true;
        search = "";
        view.rebuildEditor();
    }

    private void search(String value) {

        search = value;
    }

    public boolean buildPage() {

        if (!editingStrata) {
            return false;
        }

        if (pending != null) {
            view.note("Replace strata in " + biome() + " with all strata settings from " + pending + "?");
            view.row("Confirm replacement", this::confirmCopy);
            view.row("Cancel", this::closePicker);
            return true;
        }

        if (picking >= 0 || copying) {
            picker();
            return true;
        }

        view.row("< Surface", this::close);
        view.heading("Strata / " + biome());
        view.note("Beds repeat in order by world height. The same vertical displacement is used through each column.");
        heightControls(true);
        var s = current().strata();
        var strength = new NumberControl(2);
        view.number("Vertical variation strength", s.strength(), 0, 32,
            "Displacement in blocks. Zero produces perfectly horizontal bands.", strength::change,
            BiomeSurfaceEditor::decimal, strength::reset);
        var scale = new NumberControl(3);
        view.number("Vertical variation scale", s.scale(), .1, 256,
            "Larger values spread the same pattern over a wider area.", scale::change,
            BiomeSurfaceEditor::decimal, scale::reset);
        view.row("Copy strata from another biome", this::copy);
        view.row("Add layer", this::addLayer);
        for (int i = 0; i < s.layers().size(); i++) {
            var layer = s.layers().get(i);
            var controls = new LayerControl(i);
            view.row("Layer " + (i + 1) + ": " + layer.block(), controls::pick);
            view.number("Thickness", layer.thickness(), 1, 32, "Vertical thickness in blocks.",
                controls::thickness, BiomeSurfaceEditor::integer, controls::resetThickness);
            if (i > 0) {
                view.row("Move layer up", controls::up);
            }

            if (i + 1 < s.layers().size()) {
                view.row("Move layer down", controls::down);
            }

            if (s.layers().size() > 1) {
                view.row("Remove layer", controls::remove);
            }
        }

        return true;
    }

    private void heightControls(boolean strata) {

        var range = new HeightControls(strata);
        var heights = range.current();
        if (!strata) {
            variants.scalar("features.cover.heights.relativeToSea");
        }

        view.row("Height mode: " + (heights.relativeToSea() ? "Relative to sea level" : "Absolute Y"), range::toggle);
        if (!strata) {
            variants.scalar("features.cover.heights.minimum");
        }

        view.number("Minimum height", heights.minimum(), -4096, 4096,
            "Inclusive lower boundary, in the selected height mode.", range::minimum,
            BiomeSurfaceEditor::integer, range::resetMinimum);
        if (!strata) {
            variants.scalar("features.cover.heights.maximum");
        }

        view.number("Maximum height", heights.maximum(), -4096, 4096,
            "Inclusive upper boundary. 4096 is above the supported world ceiling.", range::maximum,
            BiomeSurfaceEditor::integer, range::resetMaximum);
    }

    private void addLayer() {

        var layers = new ArrayList<>(current().strata().layers());
        if (layers.size() < 64) {
            layers.add(new Layer("minecraft:stone", 1));
            layers(layers);
        }

        view.rebuildEditor();
    }

    private void layers(List<Layer> layers) {

        var s = current().strata();
        save(current().strata(new Strata(s.enabled(), layers, s.strength(), s.scale(), s.heights())));
    }

    private void picker() {

        view.row("< Strata", this::closePicker);
        view.search(search, copying ? "Search biome" : "Search block name or mod:block_id", this::search);
        view.row("Search", view::rebuildEditor);
        String query = search.toLowerCase(Locale.ROOT);
        if (copying) {
            var keys = new TreeSet<>(target.book().features().keySet());
            for (String key : keys) {
                if (!key.equals(biome()) && key.toLowerCase(Locale.ROOT).contains(query)) {
                    view.row(key, new CopyChoice(key, this));
                }
            }

            view.note(
                "Copies the complete strata settings, including height range and variation; other surface settings stay as they are.");
            return;
        }

        var ids = new ArrayList<Identifier>();
        for (var id : BuiltInRegistries.BLOCK.keySet()) {
            var block = BuiltInRegistries.BLOCK.getValue(id);
            if (id.toString().contains(query) || block.getName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                ids.add(id);
            }
        }

        ids.sort(Comparator.naturalOrder());
        view.note(
            "Uses default block states. Hover over unavailable blocks to see why.");
        for (var id : ids) {
            view.material(id, new BlockChoice(id));
        }
    }

    private static String decimal(double value) {

        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String integer(double value) {

        return Long.toString(Math.round(value));
    }

    private final class NumberControl {

        private final int index;

        private NumberControl(int index) {

            this.index = index;
        }

        private void change(double value) {

            var f = current();
            var c = f.cover();
            var s = f.strata();
            switch (index) {
                case 0 -> save(f.cover(new Cover(c.enabled(), value, c.angular().variation(), c.heights(), true)));
                case 1 -> save(f.cover(new Cover(c.enabled(), c.angular().threshold(), value, c.heights(), true)));
                case 2 -> save(f.strata(new Strata(s.enabled(), s.layers(), value, s.scale(), s.heights())));
                case 3 -> save(f.strata(new Strata(s.enabled(), s.layers(), s.strength(), value, s.heights())));
                default -> throw new IllegalArgumentException("Unknown surface control");
            }
        }

        private void reset() {

            change(switch (index) {
                case 0 -> Cover.defaults().angular().threshold();
                case 1 -> Cover.defaults().angular().variation();
                case 2 -> 3;
                case 3 -> 1 / .22;
                default -> throw new IllegalArgumentException("Unknown surface control");
            });
        }
    }

    private final class HeightControls {

        private final boolean strata;

        private HeightControls(boolean strata) {

            this.strata = strata;
        }

        private Heights current() {

            if (strata) {
                return BiomeSurfaceEditor.this.current().strata().heights();
            }

            return BiomeSurfaceEditor.this.current().cover().heights();
        }

        private void save(Heights heights) {

            var f = BiomeSurfaceEditor.this.current();
            if (strata) {
                var s = f.strata();
                BiomeSurfaceEditor.this.save(
                    f.strata(new Strata(s.enabled(), s.layers(), s.strength(), s.scale(), heights)));
            }
            else {
                var c = f.cover();
                BiomeSurfaceEditor.this.save(
                    f.cover(new Cover(c.enabled(), c.threshold(), c.variation(), heights, c.degrees())));
            }
        }

        private void toggle() {

            var h = current();
            save(new Heights(!h.relativeToSea(), h.minimum(), h.maximum()));
            view.rebuildEditor();
        }

        private void minimum(double value) {

            var h = current();
            int minimum = (int) Math.round(value);
            save(new Heights(h.relativeToSea(), minimum, Math.max(minimum, h.maximum())));
        }

        private void maximum(double value) {

            var h = current();
            int maximum = (int) Math.round(value);
            save(new Heights(h.relativeToSea(), Math.min(h.minimum(), maximum), maximum));
        }

        private void resetMinimum() {

            minimum(0);
        }

        private void resetMaximum() {

            maximum(4096);
        }
    }

    private final class LayerControl {

        private final int index;

        private LayerControl(int index) {

            this.index = index;
        }

        private void pick() {

            picking = index;
            search = "";
            view.rebuildEditor();
        }

        private void thickness(double value) {

            var layers = new ArrayList<>(current().strata().layers());
            layers.set(index, new Layer(layers.get(index).block(), (int) Math.round(value)));
            layers(layers);
        }

        private void resetThickness() {

            thickness(1);
        }

        private void up() {

            move(-1);
        }

        private void down() {

            move(1);
        }

        private void move(int delta) {

            var layers = new ArrayList<>(current().strata().layers());
            Collections.swap(layers, index, index + delta);
            layers(layers);
            view.rebuildEditor();
        }

        private void remove() {

            var layers = new ArrayList<>(current().strata().layers());
            layers.remove(index);
            layers(layers);
            view.rebuildEditor();
        }
    }

    private void confirmCopy() {

        save(current().strata(target.book().features(pending).strata()));
        closePicker();
    }

    private record CopyChoice(String key, BiomeSurfaceEditor editor) implements Runnable {

        @Override
        public void run() {

            editor.pending = key;
            editor.view.rebuildEditor();
        }
    }

    private final class BlockChoice implements Runnable {

        private final Identifier id;

        private BlockChoice(Identifier id) {

            this.id = id;
        }

        @Override
        public void run() {

            var layers = new ArrayList<>(current().strata().layers());
            layers.set(picking, new Layer(id.toString(), layers.get(picking).thickness()));
            layers(layers);
            closePicker();
        }
    }
}
