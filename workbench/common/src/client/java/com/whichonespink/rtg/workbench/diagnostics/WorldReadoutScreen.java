package com.whichonespink.rtg.workbench.diagnostics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonElement;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Displays a paged diagnostic snapshot of the applied world at the camera position.
 *
 * <p>WorkbenchScreenshotDiagnostics supplies predicted terrain signals and any loaded-column
 * observations. Refresh starts a new asynchronous capture. This screen doesn't edit settings,
 * and predicted base heights aren't a measurement of the finished, decorated surface.</p>
 */
public final class WorldReadoutScreen extends PinkScreen implements WorkbenchPanel {

    private List<String> lines = List.of("Reading applied world...");
    private int page;
    private boolean started;

    public WorldReadoutScreen(Screen parent) {

        super(Component.literal("RTG world readout"), parent);
    }

    @Override
    protected void init() {

        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(8, 8, 60, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Refresh"), b -> refresh()).bounds(76, 8, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            page = Math.max(0, page - 1);
        }).bounds(8, height - 28, 30, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            page = Math.min((lines.size() - 1) / perPage(), page + 1);
        }).bounds(44, height - 28, 30, 20).build());
        if (!started) {
            started = true;
            refresh();
        }
    }

    public boolean ready() {

        return !lines.isEmpty() && lines.get(0).startsWith("APPLIED WORLD");
    }

    private int perPage() {

        return Math.max(1, (height - 86) / 13);
    }

    private void refresh() {

        lines = List.of("Reading applied world...");
        page = 0;
        WorkbenchScreenshotDiagnostics.collect(minecraft, false).whenComplete((data, error) -> minecraft.execute(() -> {
            if (error != null) {
                lines = List.of("Readout failed: " + error.getMessage());
                return;
            }

            var list = new ArrayList<String>();
            var at = data.getAsJsonArray("terrain_samples").get(0).getAsJsonObject();
            list.add("APPLIED WORLD (not the unsaved preview)");
            list.add("Seed: " + data.get("seed").getAsString());
            list.add("Column: " + at.get("x") + ", " + at.get("z") + " | Base top: Y " + at.get("base_surface_top_face_y"));
            list.add("Predicted surface biome: " + at.get("predicted_surface_biome").getAsString());
            if (data.has("loaded_column_observation")) {
                flatten(list, "Observed", data.get("loaded_column_observation"));
            }

            if (at.has("dominant_profile")) {
                list.add((at.has("selected_terrain_family") ? "Selected terrain family: " : "Dominant profile: ") + at.get("dominant_profile").getAsString());
            }

            if (at.has("arid_region_experiment")) {
                list.add("Arid experiment: " + at.get("arid_region_experiment") + " | Province: " + at.get("arid_province_weight") + " | Mesa: " + at.get("arid_mesa_weight"));
            }

            if (at.has("selection_reason")) {
                list.add("Selection: " + at.get("selection_reason").getAsString());
            }

            if (at.has("forest_regional_shape")) {
                flatten(list, "Forest region", at.get("forest_regional_shape"));
            }

            if (at.has("forest_terrain_suitable")) {
                list.add("Forest terrain suitable: " + at.get("forest_terrain_suitable"));
            }

            if (at.has("forest_woodland_signal")) {
                list.add("Forest woodland signal: " + String.format(Locale.ROOT, "%.4f", at.get("forest_woodland_signal").getAsDouble()) + " (wooded above -0.10)");
            }

            if (at.has("profile_weights_kind")) {
                list.add(at.get("profile_weights_kind").getAsString());
            }

            if (at.has("profile_weights")) {
                flatten(list, "Weight", at.get("profile_weights"));
            }

            flatten(list, "Surface signal", at.get("surface_signals"));
            flatten(list, "Density at Y", at.get("final_density_by_y"));
            list.add("F2 screenshots embed nearby/ahead JSON samples when enabled.");
            list.add("Base heights exclude decorations and later carvers.");
            lines = List.copyOf(list);
        }));
    }

    private static void flatten(List<String> lines, String prefix, JsonElement value) {

        for (var e : value.getAsJsonObject().entrySet()) {
            String v = e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber() ? String.format(Locale.ROOT, "%.5f", e.getValue().getAsDouble()) : e.getValue().getAsString();
            lines.add(prefix + " / " + e.getKey() + ": " + v);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF202720);
        int first = page * perPage();
        for (int i = first; i < Math.min(lines.size(), first + perPage()); i++) {
            g.text(font, font.plainSubstrByWidth(lines.get(i), width - 20), 10, 42 + (i - first) * 13, 0xFFEFF2E7, false);
        }

        g.text(font, "Page " + (page + 1) + " / " + ((lines.size() - 1) / perPage() + 1), 84, height - 22, 0xFFB5C0AF, false);
        super.extractRenderState(g, mx, my, delta);
    }
}
