package com.whichonespink.rtg.workbench.waypoint;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Displays a paged waypoint book with create, edit, delete and teleport controls.
 *
 * <p>Waypoints performs server-side operations asynchronously. The screen disables actions while
 * a request is pending and displays failures without replacing the current book. Page preferences
 * are kept separately from waypoint data.</p>
 *
 * <p>A successful teleport closes the panel so the saved view is visible immediately.</p>
 */
public final class WaypointScreen extends PinkScreen implements WorkbenchPanel {

    private Waypoints.State state;
    private boolean started, busy, restoredPage;
    private static final int ROW_HEIGHT = 36;
    private String status = "";
    private int page;

    public WaypointScreen(Screen parent) {

        super(Component.literal("RTG waypoints"), parent);
    }

    private int pageSize() {

        return Math.max(1, (height - 110) / ROW_HEIGHT);
    }

    private Button button(String text, int x, int y, int w, Runnable action) {

        var b = addRenderableWidget(
            new WorkbenchButton(Component.literal(text), v -> action.run(), x, y, w, 20));
        b.active = !busy;
        return b;
    }

    @Override
    protected void init() {

        button("Back", 8, 8, 55, this::onClose);
        button("Set waypoint", 70, 8, 105, () -> operation(Waypoints.read(minecraft),
            s -> minecraft.gui.setScreen(new Editor(this, s.here()))));
        button("Refresh", 182, 8, 72, () -> refresh());
        if (state != null) {
            int pages = Math.max(1, (state.book().waypoints().size() + pageSize() - 1) / pageSize());
            page = Math.min(page, pages - 1);
            rememberPage();
            int first = page * pageSize(), end = Math.min(state.book().waypoints().size(), first + pageSize());
            for (int i = first; i < end; i++) {
                var w = state.book().waypoints().get(i);
                int y = 64 + (i - first) * ROW_HEIGHT;
                button("Go", width - 152, y, 40,
                    () -> operation(Waypoints.teleport(minecraft, w.id()), s -> minecraft.gui.setScreen(null)));
                button("Edit", width - 108, y, 44, () -> minecraft.gui.setScreen(new Editor(this, w)));
                button("Delete", width - 60, y, 52, () -> minecraft.gui.setScreen(new ConfirmScreen(yes -> {
                    minecraft.gui.setScreen(this);
                    if (yes) {
                        operation(Waypoints.delete(minecraft, w.id()), s -> status = "Waypoint deleted");
                    }
                }, Component.literal("Delete waypoint?"), Component.literal(w.name()))));
            }

            button("<", 8, height - 30, 30, this::previousPage).active = !busy && page > 0;
            button(">", 44, height - 30, 30, this::nextPage).active = !busy && page < pages - 1;
        }

        if (!started) {
            started = true;
            refresh();
        }
    }

    private void previousPage() {

        page = Math.max(0, page - 1);
        rebuildWidgets();
    }

    private void nextPage() {

        page++;
        rebuildWidgets();
    }

    private void rememberPage() {

        if (state == null || !restoredPage) {
            return;
        }

        try {
            WorkbenchPreferences.saveWaypointPage(state.book().seed(), page);
        }
        catch (IOException e) {
            Rtg.LOGGER.warn("Could not save waypoint page", e);
            status = "Could not remember this page: " + e.getMessage();
        }
    }

    private void refresh() {

        operation(Waypoints.read(minecraft), s -> status = "");
    }

    private void operation(CompletableFuture<Waypoints.State> future, Consumer<Waypoints.State> done) {

        busy = true;
        status = "Working...";
        rebuildWidgets();
        future.whenComplete((s, error) -> minecraft.execute(() -> {
            busy = false;
            if (error != null) {
                status = "Failed: " + error.getMessage();
                rebuildWidgets();
                return;
            }

            state = s;
            if (!restoredPage) {
                page = WorkbenchPreferences.read().waypointPages().getOrDefault(Long.toString(s.book().seed()), 0);
                restoredPage = true;
            }

            status = "";
            rebuildWidgets();
            done.accept(s);
        }));
    }

    public boolean ready() {

        return state != null && !busy;
    }

    public Waypoints.State waypointState() {

        return state;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF141818);
        WorkbenchText.heading(g, font, "Waypoints / Saved by seed", 8, 38, width - 16, 0xFFB8DB85);
        if (state != null) {
            var list = state.book().waypoints();
            int first = page * pageSize();
            if (list.isEmpty()) {
                g.text(font, WorkbenchText.label("Set waypoint saves your current position and facing."), 8, 67,
                    0xFFBBC6C3, false);
            }

            for (int i = first; i < Math.min(list.size(), first + pageSize()); i++) {
                var w = list.get(i);
                int y = 64 + (i - first) * ROW_HEIGHT;

                // Full-width bands associate the action buttons with their bookmark.
                g.fill(4, y - 4, width - 4, y + ROW_HEIGHT - 6, (i & 1) == 0 ? 0xFF2A3130 : 0xFF1E2323);
                g.text(font, WorkbenchText.fit(font, w.name(), width - 170), 8, y, 0xFFF1F4EF, false);
                String detail = String.format(Locale.ROOT, "%.1f, %.1f, %.1f | yaw %.1f / pitch %.1f", w.x(),
                    w.y(), w.z(), w.yaw(), w.pitch());
                g.text(font, WorkbenchText.fit(font, detail, width - 16), 8, y + 20, 0xFFBBC6C3, false);
            }

            g.text(font, WorkbenchText.label("Page " + (page + 1) + " / " + Math.max(1,
                    (list.size() + pageSize() - 1) / pageSize()) + " | " + list.size() + " waypoints"), 84, height - 24,
                0xFFBBC6C3, false);
        }

        g.text(font, WorkbenchText.fit(font, status, width - 16), 8, height - 46, 0xFFFFCD91, false);
        super.extractRenderState(g, mx, my, delta);
    }

    private static final class Editor extends PinkScreen implements WorkbenchPanel {

        private final WaypointScreen owner;
        private Waypoints.Waypoint value;
        private final String[] labels = {"Name", "X", "Y", "Z", "Yaw", "Pitch"};
        private String[] text;
        private String error = "";
        private boolean busy;

        Editor(WaypointScreen owner, Waypoints.Waypoint value) {

            super(Component.literal("Edit waypoint"), owner);
            this.owner = owner;
            this.value = value;
            text = new String[]{value.name(), Double.toString(value.x()), Double.toString(value.y()), Double.toString(
                value.z()), Float.toString(value.yaw()), Float.toString(value.pitch())};
        }

        private Button button(String name, int x, int y, int w, Runnable action) {

            var b = addRenderableWidget(
                new WorkbenchButton(Component.literal(name), v -> action.run(), x, y, w, 20));
            b.active = !busy;
            return b;
        }

        @Override
        protected void init() {

            button("Cancel", 8, 8, 65, this::onClose);
            button("Use current location", 80, 8, 155, () -> {
                busy = true;
                rebuildWidgets();
                Waypoints.read(minecraft).whenComplete((s, e) -> minecraft.execute(() -> {
                    busy = false;
                    if (e != null) {
                        error = e.getMessage();
                    }
                    else {
                        var p = s.here();
                        value = new Waypoints.Waypoint(value.id(), value.name(), p.dimension(), p.x(), p.y(),
                            p.z(), p.yaw(), p.pitch());
                        text = new String[]{text[0], Double.toString(p.x()), Double.toString(p.y()), Double.toString(
                            p.z()), Float.toString(p.yaw()), Float.toString(p.pitch())};
                    }

                    rebuildWidgets();
                }));
            });
            for (int i = 0; i < 6; i++) {
                int x = i == 0 ? 58 : ((i - 1) % 3) * (width / 3) + 46;
                int y = i == 0 ? 55 : 92 + ((i - 1) / 3) * 37;
                int w = i == 0 ? width - 70 : width / 3 - 58;
                var box = addRenderableWidget(new WorkbenchField(font, x, y, w, 20, Component.literal(labels[i])));
                box.setMaxLength(i == 0 ? 64 : 25);
                box.setValue(text[i]);
                final int index = i;
                box.setResponder(v -> text[index] = v);
                box.active = !busy;
            }

            button("Save", width - 78, height - 28, 70, () -> {
                try {
                    var w = new Waypoints.Waypoint(value.id(), text[0], value.dimension(),
                        Double.parseDouble(text[1]), Double.parseDouble(text[2]), Double.parseDouble(text[3]),
                        Float.parseFloat(text[4]), Float.parseFloat(text[5]));
                    busy = true;
                    rebuildWidgets();
                    Waypoints.save(minecraft, w).whenComplete((s, e) -> minecraft.execute(() -> {
                        busy = false;
                        if (e != null) {
                            error = e.getMessage();
                            rebuildWidgets();
                        }
                        else {
                            owner.state = s;
                            owner.status = "Waypoint saved";
                            minecraft.gui.setScreen(owner);
                        }
                    }));
                }
                catch (Exception e) {
                    error = e.getMessage() == null ? "Invalid values" : e.getMessage();
                }
            });
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

            g.fill(0, 0, width, height, 0xFF141818);
            g.text(font, WorkbenchText.label("Edit waypoint | " + value.dimension()), 8, 37, 0xFFF1F4EF, false);
            g.text(font, WorkbenchText.label("Name"), 8, 61, 0xFFF1F4EF, false);
            for (int i = 1; i < 6; i++) {
                g.text(font, WorkbenchText.label(labels[i]), 8 + ((i - 1) % 3) * (width / 3), 98 + ((i - 1) / 3) * 37,
                    0xFFF1F4EF, false);
            }

            g.text(font, WorkbenchText.fit(font, error, width - 16), 8, height - 46, 0xFFFF8585, false);
            super.extractRenderState(g, mx, my, delta);
        }
    }
}
