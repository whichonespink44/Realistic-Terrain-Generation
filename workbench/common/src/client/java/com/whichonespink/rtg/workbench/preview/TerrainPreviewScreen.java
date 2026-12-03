package com.whichonespink.rtg.workbench.preview;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;
import com.whichonespink.rtg.workbench.diagnostics.WorldReadoutScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.terrain.WorkbenchTerrainControls;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.waypoint.WaypointScreen;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Edits terrain controls alongside a sampled comparison of draft and reference terrain.
 *
 * <p>A single worker samples private TerrainSampler instances and retains a small height-grid
 * cache. Revision checks discard obsolete results, while TerrainMesh handles camera changes
 * without resampling. Closing the screen cancels work and releases its texture.</p>
 *
 * <p>The preview shows base terrain rather than decorated chunks. Keeping edits and applying them
 * through world regeneration remain separate actions.</p>
 */
public final class TerrainPreviewScreen extends PinkScreen implements WorkbenchPanel {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        var t = new Thread(r, "RTG terrain preview");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong revision = new AtomicLong();
    private Future<?> work;
    private GenerationSettings draft, applied, comparison;
    private final boolean organised;
    private long seed, changed;
    private int centreX, centreZ, span = 512, page, perPage = 5, side = 190;
    private boolean showReference, dirty, loading, readable = true;
    private String status = "", comparisonName = "Applied", error;
    private volatile Plot plot;

    private record Plot(int[] draft, int[] reference, int size, int span, int x, int z, String referenceName,
                        long revision) {

    }

    private record GridKey(GenerationSettings settings, int x, int z, int span, int size) {

    }

    // Worker-thread only, bounded to four surfaces. Published grids are immutable.
    private final LinkedHashMap<GridKey, int[]> grids = new LinkedHashMap<>(8, .75f, true);
    private TerrainMesh.Camera camera = TerrainMesh.Camera.defaults(), renderedCamera;
    private Plot renderedPlot;
    private boolean renderedReference;
    private int textureWidth, textureHeight, dragButton = -1;
    private DynamicTexture texture;
    private static final Identifier TEXTURE = Rtg.id(
        "workbench/terrain_preview");

    public TerrainPreviewScreen(Screen parent) {

        super(Component.literal("3D terrain preview"), parent);
        organised = parent instanceof WorkbenchScreen;
    }

    @Override
    protected void init() {

        if (draft == null) {
            try {
                var server = minecraft.getSingleplayerServer();
                if (!WorkbenchWorldAccess.supported(server)) {
                    throw new IllegalStateException("Select the RTG world type first");
                }

                var level = server.getLevel(Level.OVERWORLD);
                seed = level.getSeed();
                centreX = minecraft.player.blockPosition().getX();
                centreZ = minecraft.player.blockPosition().getZ();
                draft = GenerationSettingsStore.read(seed, server);
                applied = WorldSettingsSnapshot.applied(server);
                comparison = applied;
                matchPlayerView();
            }
            catch (Exception e) {
                readable = false;
                error = "Cannot read source settings: " + e.getMessage();
                draft = applied = comparison = GenerationSettings.defaults();
            }
        }

        side = Math.min(190, Math.max(135, width / 3));
        perPage = Math.max(1, Math.min(5, (height - 150) / 43));
        page = Math.min(page, ((WorkbenchTerrainControls.controlCount(draft) - 1) / perPage));
        button("Back", 8, 8, 48, this::onClose);
        button("Pin edits", 62, 8, 65, () -> {
            comparison = draft;
            comparisonName = "Pinned";
            rebuildWidgets();
            schedule();
        });
        button("Compare", 133, 8, 89, () -> {
            comparison = applied;
            comparisonName = "Applied";
            rebuildWidgets();
            schedule();
        });
        if (!organised) {
            button("Restore baseline", 228, 8, 108, () -> {
                draft = GenerationSettings.defaults();
                dirty = true;
                error = null;
                rebuildWidgets();
                schedule();
            });
        }

        if (!organised) {
            button("Complete", 342, 8, 77, () -> {
                draft = GenerationSettings.completePreset();
                page = 0;
                dirty = true;
                error = null;
                rebuildWidgets();
                schedule();
            }).setTooltip(Tooltip.create(Component.literal(
                "Load the complete 55-biome experiment. Profiles restores the earlier three-profile experiment.")));
        }

        int first = page * perPage, last = Math.min(WorkbenchTerrainControls.controlCount(draft), first + perPage);
        for (int i = first; i < last; i++) {
            final int index = WorkbenchTerrainControls.controlIndex(draft, i);
            int y = 71 + (i - first) * 43;
            var slider = addRenderableWidget(new Control(8, y, side - 40, index));
            slider.setTooltip(Tooltip.create(Component.literal(WorkbenchTerrainControls.help(index))));
            button("R", side - 28, y, 22, () -> {
                draft = WorkbenchTerrainControls.edit(draft, index,
                    WorkbenchTerrainControls.value(GenerationSettings.defaults(), index));
                dirty = true;
                rebuildWidgets();
                schedule();
            }).setTooltip(Tooltip.create(Component.literal("Restore this control's baseline")));
        }

        if (!organised) {
            button("Waypoints", 8, height - 91, side / 2 - 10, () -> {
                if (save()) {
                    minecraft.gui.setScreen(new WaypointScreen(this));
                }
            });
        }

        button("<", 8, height - 65, 28, () -> {
            page = Math.max(0, page - 1);
            rebuildWidgets();
        });
        button(">", side - 36, height - 65, 28, () -> {
            page = Math.min((WorkbenchTerrainControls.controlCount(draft) - 1) / perPage, page + 1);
            rebuildWidgets();
        });
        int gx = side + 10;
        button(showReference ? comparisonName : "Edits", gx, 36, 70, () -> {
            showReference = !showReference;
            rebuildWidgets();
        });
        button(span + " blocks", gx + 74, 36, 78, () -> {
            if (span == 128) {
                span = 256;
            }
            else if (span == 256) {
                span = 512;
            }
            else if (span == 512) {
                span = 1024;
            }
            else if (span == 1024) {
                span = 2048;
            }
            else {
                span = 128;
            }

            rebuildWidgets();
            schedule();
        });
        button("At player", gx + 156, 36, 72, () -> {
            centreX = minecraft.player.blockPosition().getX();
            centreZ = minecraft.player.blockPosition().getZ();
            rebuildWidgets();
            schedule();
        });
        button("Match view", gx + 156, 60, 72, () -> {
            matchPlayerView();
            rebuildWidgets();
            schedule();
        }).setTooltip(Tooltip.create(Component.literal(
            "Align with your facing direction and centre the preview a quarter of its width ahead of you. Looking level or upward uses a shallow downward overview.")));
        coordinate(gx, 60, true);
        coordinate(gx + 78, 60, false);
        button("Save draft & back", 8, height - 28, 115, this::onClose);
        if (!organised) {
            button("Profiles", 128, height - 28, 65, () -> {
                draft = GenerationSettings.profilesPreset();
                page = 0;
                dirty = true;
                error = null;
                rebuildWidgets();
                schedule();
            }).setTooltip(Tooltip.create(Component.literal(
                "Load coordinated lowland plains, uplands and rugged mountains. Apply to regenerate the Overworld.")));
        }

        if (!organised) {
            button("Readout", 197, height - 28, 82, () -> minecraft.gui.setScreen(new WorldReadoutScreen(this)));
        }

        button("Apply & Reopen", width - 130, height - 28, 122, () -> {
            if (save() && WorldRegeneration.request(minecraft, draft) == 0) {
                error = "Apply failed; see chat.";
            }
        });
        if (!loading && (plot == null || plot.revision != revision.get())) {
            schedule();
        }
    }

    private Button button(String label, int x, int y, int w, Runnable action) {

        return addRenderableWidget(
            Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private void matchPlayerView() {

        var player = minecraft.player;
        camera = TerrainMesh.Camera.fromFacing(player.getYRot(), player.getXRot());
        double yaw = Math.toRadians(player.getYRot()), ahead = span * .25;
        centreX = (int) Math.round(player.getX() - Math.sin(yaw) * ahead);
        centreZ = (int) Math.round(player.getZ() + Math.cos(yaw) * ahead);
    }

    private void coordinate(int x, int y, boolean isX) {

        var box = addRenderableWidget(
            new EditBox(font, x + 12, y, 62, 20, Component.literal(isX ? "Centre X" : "Centre Z")));
        box.setMaxLength(10);
        box.setValue(Integer.toString(isX ? centreX : centreZ));
        box.setResponder(value -> {
            try {
                int n = Integer.parseInt(value);
                if (Math.abs((long) n) > 29_000_000) {
                    throw new IllegalArgumentException();
                }

                if (isX) {
                    centreX = n;
                }
                else {
                    centreZ = n;
                }

                box.setTextColor(0xFFEFF2E7);
                schedule();
            }
            catch (Exception e) {
                box.setTextColor(0xFFFF8585);
            }
        });
    }

    private void schedule() {

        revision.incrementAndGet();
        changed = System.nanoTime();
        status = "Updating...";
        if (work != null) {
            work.cancel(true);
        }

        loading = false;
    }

    @Override
    public void tick() {

        super.tick();
        if (changed != 0 && !loading && System.nanoTime() - changed > 200_000_000L) {
            changed = 0;
            sample();
        }

        if (dirty && System.nanoTime() - lastEdit > 1_000_000_000L) {
            save();
        }
    }

    private long lastEdit;

    private boolean save() {

        if (!readable) {
            return false;
        }

        try {
            if (dirty) {
                GenerationSettingsStore.save(seed, draft);
                dirty = false;
            }

            return true;
        }
        catch (Exception e) {
            error = "Could not retain edits: " + e.getMessage();
            lastEdit = System.nanoTime();
            return false;
        }
    }

    @Override
    public void onClose() {

        if (!readable || save()) {
            super.onClose();
        }
    }

    @Override
    public void removed() {

        revision.incrementAndGet();
        loading = false;
        changed = 0;
        if (work != null) {
            work.cancel(true);
        }

        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE);
            texture = null;
        }

        super.removed();
    }

    public JsonObject diagnosticView() {

        var gson = new Gson();
        var out = new JsonObject();
        out.add("draft", gson.toJsonTree(draft));
        out.add("applied", gson.toJsonTree(applied));
        out.add("comparison", gson.toJsonTree(comparison));
        out.addProperty("showing", showReference ? comparisonName : "Edits");
        out.addProperty("centre_x", centreX);
        out.addProperty("centre_z", centreZ);
        out.addProperty("span", span);
        out.add("preview_camera", gson.toJsonTree(camera));
        out.addProperty("preview_ready", previewReady());
        return out;
    }

    public boolean previewReady() {

        return plot != null && !loading && changed == 0 && plot.revision == revision.get();
    }

    public String previewError() {

        return error;
    }

    private void sample() {

        var server = minecraft.getSingleplayerServer();
        if (server == null) {
            return;
        }

        var level = server.getLevel(Level.OVERWORLD);
        var registries = server.registryAccess();
        var biomes = level.getChunkSource().getGenerator().getBiomeSource();
        var settings = draft;
        var ref = comparison;
        int x = centreX, z = centreZ, distance = span;
        String refName = comparisonName;
        long version = revision.get();
        loading = true;
        work = WORKER.submit(() -> {
            long started = System.nanoTime();
            try {
                TerrainSampler a = null, b = null;
                for (int count : new int[]{16, 64}) {
                    var key = new GridKey(settings, x, z, distance, count);
                    var refKey = new GridKey(ref, x, z, distance, count);
                    int[] h = grids.get(key), r = grids.get(refKey);
                    if (h == null) {
                        if (a == null) {
                            a = new TerrainSampler(registries, biomes, seed, settings);
                        }

                        h = sampleGrid(a, key, version);
                        cache(key, h);
                    }

                    if (settings.equals(ref)) {
                        r = h;
                    }
                    else if (r == null) {
                        if (b == null) {
                            b = new TerrainSampler(registries, biomes, seed, ref);
                        }

                        r = sampleGrid(b, refKey, version);
                        cache(refKey, r);
                    }

                    if (revision.get() != version || Thread.currentThread().isInterrupted()) {
                        return;
                    }

                    var result = new Plot(h, r, count, distance, x, z, refName, version);
                    double seconds = (System.nanoTime() - started) / 1_000_000_000.0;
                    minecraft.execute(() -> {
                        if (revision.get() == version) {
                            plot = result;
                            if (count == 16) {
                                status = "16x16 preview; refining...";
                            }
                            else {
                                status = String.format(Locale.ROOT,
                                    "64x64 surface | %.1fs | %.1f-block spacing", seconds, distance / 63.0);
                            }
                        }
                    });
                }

                minecraft.execute(() -> {
                    if (revision.get() == version) {
                        loading = false;
                        if (error != null && error.startsWith("Preview failed:")) {
                            error = null;
                        }
                    }
                });
            }
            catch (CancellationException ignored) {
            }
            catch (Exception e) {
                minecraft.execute(() -> {
                    if (revision.get() == version) {
                        loading = false;
                        error = "Preview failed: " + e.getMessage();
                    }
                });
            }
        });
    }

    private int[] sampleGrid(TerrainSampler sampler, GridKey key, long version) {

        int[] heights = new int[key.size * key.size];
        for (int z = 0; z < key.size; z++) {
            for (int x = 0; x < key.size; x++) {
                if (Thread.currentThread().isInterrupted() || revision.get() != version) {
                    throw new CancellationException();
                }

                int wx = key.x - key.span / 2 + (int) Math.round(x * key.span / (double) (key.size - 1));
                int wz = key.z - key.span / 2 + (int) Math.round(z * key.span / (double) (key.size - 1));
                heights[z * key.size + x] = sampler.height(wx, wz);
            }
        }

        return heights;
    }

    private void cache(GridKey key, int[] value) {

        grids.put(key, value);
        while (grids.size() > 4) {
            grids.remove(grids.keySet().iterator().next());
        }
    }

    public int previewGridSize() {

        return plot == null ? 0 : plot.size;
    }

    public TerrainMesh.Camera previewCamera() {

        return camera;
    }

    private final class Control extends AbstractSliderButton {

        private final int index;

        Control(int x, int y, int w, int i) {

            super(x, y, w, 20, Component.empty(),
                (WorkbenchTerrainControls.value(draft, i) - WorkbenchTerrainControls.minimum(i))
                    / (WorkbenchTerrainControls.maximum(i) - WorkbenchTerrainControls.minimum(i)));
            index = i;
            updateMessage();
        }

        private double amount() {

            return Math.round((WorkbenchTerrainControls.minimum(index)
                + value * (WorkbenchTerrainControls.maximum(index) - WorkbenchTerrainControls.minimum(index)))
                * 100) / 100.0;
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.literal(
                String.format(Locale.ROOT, "%.2f%s", amount(), WorkbenchTerrainControls.unit(index))));
        }

        @Override
        protected void applyValue() {

            draft = WorkbenchTerrainControls.edit(draft, index, amount());
            dirty = true;
            lastEdit = System.nanoTime();
            schedule();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF202720);
        g.fill(0, 32, side, height - 34, 0xFF29302A);
        String terrainLabel;
        if (draft.complete()) {
            terrainLabel = "RTG complete terrain";
        }
        else if (draft.profiles()) {
            terrainLabel = "RTG terrain profiles";
        }
        else if (draft.customTerrain()) {
            terrainLabel = "Base terrain";
        }
        else {
            terrainLabel = "RTG Overworld terrain";
        }

        g.text(font, terrainLabel, 8, 38, 0xFFEFF2E7, false);
        for (int i = page * perPage; i < Math.min(WorkbenchTerrainControls.controlCount(draft),
            (page + 1) * perPage); i++) {
            g.text(font, WorkbenchTerrainControls.label(WorkbenchTerrainControls.controlIndex(draft, i)), 8,
                60 + (i - page * perPage) * 43, 0xFFEFF2E7,
                false);
        }

        g.text(font, (page * perPage + 1) + "-" + Math.min(WorkbenchTerrainControls.controlCount(draft),
                (page + 1) * perPage) + " / " + WorkbenchTerrainControls.controlCount(draft), 42, height - 59, 0xFFB5C0AF,
            false);
        g.text(font, "X", side + 10, 66, 0xFFEFF2E7, false);
        g.text(font, "Z", side + 88, 66, 0xFFEFF2E7, false);
        int left = side + 8, top = 99, right = width - 8, bottom = height - 60;
        if (right > left && bottom > top) {
            g.fill(left, top, right, bottom, 0xFF151D19);
            var p = plot;
            if (p != null) {
                renderMesh(p, right - left, bottom - top);
                g.blit(TEXTURE, left, top, right, bottom, 0, 1, 0, 1);
                String label = (showReference ? p.referenceName : "Edits") + " | " + p.span + "x" + p.span + " blocks | Y scale 1:1";
                g.text(font, font.plainSubstrByWidth(label, right - left), left, top - 12, 0xFFB5C0AF, false);
            }

            compass(g, right - 31, top + 30);
            g.text(font, font.plainSubstrByWidth("Drag: orbit | Right-drag: pan | Wheel: zoom", right - left), left,
                bottom + 4, 0xFFB5C0AF, false);
        }

        String message = error != null ? error : status;
        g.text(font, font.plainSubstrByWidth(message, width - 16), 8, height - 43,
            error != null ? 0xFFFF8585 : 0xFFB5C0AF, false);
        super.extractRenderState(g, mx, my, delta);
    }

    private void compass(GuiGraphicsExtractor g, int x, int y) {

        g.fill(x - 27, y - 27, x + 27, y + 38, 0xC0151D19);
        String[] names = {"N", "E", "S", "W"};
        int[] dx = {0, 1, 0, -1}, dz = {-1, 0, 1, 0};
        for (int i = 0; i < 4; i++) {
            double px = camera.compassX(dx[i], dz[i]), py = camera.compassY(dx[i], dz[i]);
            int colour = i == 0 ? 0xFFFFAD83 : 0xFFEFF2E7;
            for (int r = 3; r < 15; r += 3) {
                int xx = x + (int) Math.round(px * r), yy = y + (int) Math.round(py * r);
                g.fill(xx, yy, xx + 1, yy + 1, colour);
            }

            g.text(font, names[i], x + (int) Math.round(px * 21) - font.width(names[i]) / 2,
                y + (int) Math.round(py * 21) - 4, colour, false);
        }

        String label = "View " + camera.heading();
        g.text(font, label, x - font.width(label) / 2, y + 28, 0xFFB5C0AF, false);
    }

    private void renderMesh(Plot p, int width, int height) {

        double factor = Math.min(2, Math.min(1024.0 / width, 768.0 / height));
        int tw = Math.max(1, (int) (width * factor)), th = Math.max(1, (int) (height * factor));
        if (texture != null && renderedPlot == p && camera.equals(
            renderedCamera) && renderedReference == showReference && textureWidth == tw && textureHeight == th) {
            return;
        }

        var rasterCamera = new TerrainMesh.Camera(camera.yaw(), camera.pitch(), camera.zoom(),
            camera.panX() * factor / 2, camera.panY() * factor / 2);
        int[] pixels = TerrainMesh.render(showReference ? p.reference : p.draft, p.size, p.span, tw, th, rasterCamera);
        var image = new NativeImage(tw, th, false);
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                image.setPixel(x, y, pixels[y * tw + x]);
            }
        }

        if (texture == null || textureWidth != tw || textureHeight != th) {
            if (texture != null) {
                minecraft.getTextureManager().release(TEXTURE);
            }

            texture = new DynamicTexture(() -> "RTG terrain preview", image);
            minecraft.getTextureManager().register(TEXTURE, texture);
        }
        else {
            texture.setPixels(image);
            texture.upload();
        }

        textureWidth = tw;
        textureHeight = th;
        renderedPlot = p;
        renderedCamera = camera;
        renderedReference = showReference;
    }

    private boolean inViewport(double x, double y) {

        return x >= side + 8 && x < width - 8 && y >= 99 && y < height - 60;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (inViewport(event.x(), event.y()) && (event.button() == 0 || event.button() == 1 || event.button() == 2)) {
            dragButton = event.button();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (dragButton >= 0) {
            camera = dragButton == 0 ? camera.orbit(dx, dy) : camera.pan(dx, dy);
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        if (dragButton >= 0) {
            dragButton = -1;
            return true;
        }

        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (inViewport(x, y)) {
            camera = camera.zoom(vertical);
            return true;
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }
}
