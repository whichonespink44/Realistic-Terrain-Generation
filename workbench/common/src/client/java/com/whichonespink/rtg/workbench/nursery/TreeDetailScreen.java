package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.pinklib.client.gui.PinkScrollbar;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.settings.RootedTreeSettings;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * A working specimen with explicit recipe application and shared-name saving.
 */
public final class TreeDetailScreen extends PinkScreen implements WorkbenchPanel {

    private static final int SIZE = 512;
    private static final Identifier TEXTURE = Rtg.id("workbench/tree_detail");
    private static final ExecutorService RENDERER = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("RTG tree detail").factory());
    private final TreeDetailModel model;
    private final Predicate<TreeBrushSettings.Variant> apply;
    private final PinkScrollbar scroll = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final List<Placed> controls = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final Map<EditBox, TreeDetailModel.Control> ranges = new IdentityHashMap<>();
    private final Set<TreeDetailModel.Control> invalid = EnumSet.noneOf(TreeDetailModel.Control.class);
    private CompletableFuture<TreeSpecimenCapture.Snapshot> capture;
    private TreeBrushSettings.Variant capturedVariant;
    private TreeSpecimenImage.Preparation preparation;
    private TreeSpecimenImage.Prepared prepared;
    private CompletableFuture<int[]> rendering;
    private Object models;
    private boolean texture, closed, cameraDirty = true;
    private int revision, renderingRevision;
    private double yaw = Math.PI / 4, pitch = Math.asin(.4), zoom = 1, panX, panY;
    private int panelX, panelWidth, bottom, y;
    private String seedText = Long.toString(TreeSpecimenCapture.SEED);
    private String primary, friendly;
    private String status = "Preparing specimen...";
    private Button previewButton, applyButton;
    private EditBox seedField, sampleField;
    private boolean invalidSample;
    private int capturedSampleSize;
    private long capturedSeed;
    private TreePresetLibrary.Preset preset;
    private String presetName = "";
    private boolean confirmDelete;
    private int materialPicker, settingsScroll;
    private String materialSearch = "";
    private final Map<Button, String> materialChoices = new IdentityHashMap<>();

    private record Placed(AbstractWidget widget, int row) {

    }

    private record Label(String text, int row) {

    }

    private record Capture(ServerLevel world, BlockPos centre, TreeBrushSettings.Variant variant, int sampleSize,
                           long seed)
        implements Supplier<TreeSpecimenCapture.Snapshot> {

        @Override
        public TreeSpecimenCapture.Snapshot get() {

            return TreeSpecimenCapture.capture(world, centre, variant,
                sampleSize, seed);
        }
    }

    private record Raster(TreeSpecimenImage.Prepared prepared, double yaw, double pitch, double zoom,
                          double panX, double panY) implements Supplier<int[]> {

        @Override
        public int[] get() {

            return prepared.rasterise(SIZE, yaw, pitch, zoom, panX, panY);
        }
    }

    private record Change(TreeDetailScreen screen, TreeDetailModel.Control control) implements Consumer<String> {

        @Override
        public void accept(String text) {

            try {
                screen.model.change(control, Double.parseDouble(text));
                screen.invalid.remove(control);
                if (screen.sampleField != null && !screen.model.randomSampleSize()) {
                    screen.sampleField.setValue(Integer.toString(screen.model.sampleSize(0)));
                }
                screen.status = "Settings changed; press Preview to regenerate.";
            }
            catch (RuntimeException exception) {
                screen.invalid.add(control);
                screen.status = "Check " + control.label + " (" + screen.model.minimum(
                    control) + " to " + screen.model.maximum(control) + ").";
            }
        }
    }

    public TreeDetailScreen(Screen parent, TreeBrushSettings.Variant variant,
                            Predicate<TreeBrushSettings.Variant> apply) {

        this(parent, variant, apply, null, TreeSpecimenCapture.SEED);
    }

    public TreeDetailScreen(Screen parent, TreeBrushSettings.Variant variant,
                            Predicate<TreeBrushSettings.Variant> apply, TreePresetLibrary.Preset preset, long seed) {

        super(Component.literal("Tree details"), parent);
        this.preset = preset;
        presetName = preset == null ? "" : preset.name();
        seedText = Long.toString(seed);
        model = new TreeDetailModel(variant);
        this.apply = apply;
        var names = TreeNames.get(variant.generator());
        primary = names.primary();
        friendly = names.friendly();
    }

    @Override
    protected void init() {

        closed = false;
        controls.clear();
        labels.clear();
        ranges.clear();
        invalid.clear();
        panelWidth = Math.min(230, width / 2 - 12);
        panelX = width - panelWidth - 12;
        bottom = height - 56;
        y = 0;
        materialChoices.clear();
        if (materialPicker == 0) {
            buildSettings();
        }
        else {
            buildMaterials();
        }

        scroll.configure(width - 9, 32, Math.max(1, bottom - 32), Math.max(1, bottom - 32), y);
        position();
        previewButton = addRenderableWidget(
            new WorkbenchButton(Component.literal("Preview"), this::preview, panelX, height - 48, panelWidth, 20));
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Back"), this::back, 10, height - 26, 70, 20));
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Reset view"), this::resetView, 86, height - 26, 90, 20));
        if (apply != null) {
            applyButton = addRenderableWidget(
                new WorkbenchButton(Component.literal("Use these settings"), this::use, panelX, height - 26, panelWidth,
                    20));
        }

        if (capture == null && preparation == null && prepared == null) {
            preview(null);
        }
    }

    private void buildSettings() {

        TreeType materialTree = model.variant().generator();
        if (!materialTree.nativeFeature()) {
            row("Palette: " + model.variant().palette(), this::openPalette);
            row((materialTree.mushroom() ? "Stem: " : "Wood: ") + materialLabel(model.variant().woodBlock()),
                this::openWood);
            if (materialTree.hasFoliage()) {
                row((materialTree.mushroom() ? "Cap: " : "Leaves: ") + materialLabel(model.variant().foliageBlock()),
                    this::openFoliage);
                String part = materialTree.mushroom() ? "Cap: " : "Leaves: ";
                row(part + (model.variant().leaves() ? "ON" : "OFF"), this::leaves);
            }
        }

        input("Preset name", presetName, this::presetNameChanged);
        row(preset == null ? "Save as preset" : "Save as new preset", this::saveNewPreset);
        if (preset != null) {
            row("Update preset", this::updatePreset);
            row("Rename preset", this::renamePreset);
            row(confirmDelete ? "Confirm delete preset" : "Delete preset", this::deletePreset);
        }

        input("Base / Latin name", primary, this::primaryChanged);
        input("Friendly name", friendly, this::friendlyChanged);
        row("Save shared names", this::saveNames);
        seedField = input("Specimen seed", seedText, this::seedChanged);
        row("Next seed", this::nextSeed);
        row(model.randomSampleSize() ? "Sample size: Random" : "Sample size: Manual", this::sampleMode);
        sampleField = null;
        invalidSample = false;
        if (!model.randomSampleSize()) {
            sampleField = input("Sample size", Integer.toString(model.sampleSize(0)), this::sampleChanged);
        }
        for (var control : model.controls()) {
            EditBox field = input(control.label, Double.toString(model.value(control)), new Change(this, control));
            ranges.put(field, control);
        }

        TreeType tree = model.variant().generator();
        if (tree.rootedOptions()) {
            row(model.variant().roots() == null ? "Independent roots: OFF" : "Independent roots: ON", this::roots);
        }

        row("Reset tree settings", this::resetSettings);
    }

    private static String materialLabel(String id) {

        return id == null ? "Palette default" : id;
    }

    private void openPalette(Button button) {

        openMaterials(1);
    }

    private void openWood(Button button) {

        openMaterials(2);
    }

    private void openFoliage(Button button) {

        openMaterials(3);
    }

    private void openMaterials(int picker) {

        settingsScroll = scroll.value();
        materialPicker = picker;
        materialSearch = "";
        scroll.setValue(0);
        rebuildWidgets();
    }

    private void backToSettings(Button button) {

        materialPicker = 0;
        scroll.setValue(settingsScroll);
        rebuildWidgets();
    }

    private void searchMaterials(String value) {

        materialSearch = value;
    }

    private void refreshMaterials(Button button) {

        scroll.setValue(0);
        rebuildWidgets();
    }

    private void buildMaterials() {

        row("< Tree settings", this::backToSettings);
        input("Search name or namespace:block_id", materialSearch, this::searchMaterials);
        row("Search", this::refreshMaterials);
        if (materialPicker != 1) {
            row("Use palette default", this::clearMaterial);
        }

        String query = materialSearch.strip().toLowerCase(Locale.ROOT);
        if (materialPicker == 1) {
            for (TreePalette palette : TreePalette.forTree(model.variant().generator())) {
                String label = palette.label() + " (" + palette.id() + ")";
                if (label.toLowerCase(Locale.ROOT).contains(query)) {
                    materialChoices.put(row(label, this::chooseMaterial), palette.id());
                }
            }

            return;
        }

        List<Identifier> ids = new ArrayList<>(BuiltInRegistries.BLOCK.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));
        for (Identifier id : ids) {
            var block = BuiltInRegistries.BLOCK.getValue(id);
            var state = block.defaultBlockState();
            String label = block.getName().getString() + " (" + id + ")";
            if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()
                || !label.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }

            materialChoices.put(row(label, this::chooseMaterial), id.toString());
        }
    }

    private void clearMaterial(Button button) {

        applyMaterial(null);
    }

    private void chooseMaterial(Button button) {

        applyMaterial(materialChoices.get(button));
    }

    private void applyMaterial(String id) {

        var variant = model.variant();
        if (materialPicker == 1) {
            variant = variant.palette(id);
        }
        else if (materialPicker == 2) {
            variant = variant.materials(id, variant.foliageBlock());
        }
        else {
            variant = variant.materials(variant.woodBlock(), id);
        }

        String error = TreePresetLibrary.availability(variant);
        if (error != null) {
            status = error;
            return;
        }

        model.variant(variant);
        status = "Materials changed; press Preview to regenerate.";
        backToSettings(null);
    }

    private void presetNameChanged(String value) {

        presetName = value;
        confirmDelete = false;
    }

    private void saveNewPreset(Button button) {

        savePreset(false);
    }

    private void updatePreset(Button button) {

        savePreset(true);
    }

    private void savePreset(boolean update) {

        if (!invalid.isEmpty()) {
            status = "Preset not saved: check the highlighted settings.";
            return;
        }

        try {
            var library = TreePresetLibrary.forGame(minecraft.gameDirectory.toPath());
            String error = TreePresetLibrary.availability(model.variant());
            if (error != null) {
                throw new IllegalArgumentException(error);
            }

            long seed = Long.parseLong(seedText);
            if (update) {
                preset = library.update(preset, presetName, model.variant(), seed);
            }
            else {
                preset = library.create(presetName, model.variant(), seed);
            }

            presetName = preset.name();
            confirmDelete = false;
            status = "Preset saved. Existing recipes are unchanged.";
            rebuildWidgets();
        }
        catch (Exception exception) {
            status = "Preset not saved: " + exception.getMessage();
        }
    }

    private void renamePreset(Button button) {

        try {
            preset = TreePresetLibrary.forGame(minecraft.gameDirectory.toPath())
                .update(preset, presetName, preset.variant(), preset.seed());
            presetName = preset.name();
            status = "Preset renamed; saved tree settings are unchanged.";
        }
        catch (Exception exception) {
            status = "Preset not renamed: " + exception.getMessage();
        }
    }

    private void deletePreset(Button button) {

        if (!confirmDelete) {
            confirmDelete = true;
            button.setMessage(Component.literal("Confirm delete preset"));
            status = "Click again to delete this library entry. Existing recipes will remain unchanged.";
            return;
        }

        try {
            TreePresetLibrary.forGame(minecraft.gameDirectory.toPath()).delete(preset);
            preset = null;
            confirmDelete = false;
            status = "Preset deleted. Existing recipes are unchanged.";
            rebuildWidgets();
        }
        catch (Exception exception) {
            status = "Preset not deleted: " + exception.getMessage();
        }
    }

    private void primaryChanged(String value) {

        primary = value;
    }

    private void friendlyChanged(String value) {

        friendly = value;
    }

    private void seedChanged(String value) {

        seedText = value;
    }

    private void sampleMode(Button button) {

        model.randomSampleSize(!model.randomSampleSize());
        status = "Sample mode changed; press Preview to regenerate.";
        rebuildWidgets();
    }

    private void sampleChanged(String value) {

        try {
            model.manualSampleSize(Integer.parseInt(value));
            invalidSample = false;
            status = "Sample size changed; press Preview to regenerate.";
        }
        catch (RuntimeException exception) {
            invalidSample = true;
            status = "Enter a whole-number sample size from " + model.variant().minHeight()
                + " to " + model.variant().maxHeight() + ".";
        }
    }

    private EditBox input(String label, String value, Consumer<String> changed) {

        labels.add(new Label(label, y));
        y += 12;
        var box = new WorkbenchField(font, panelX, 32 + y, panelWidth - 8, 20, Component.literal(label));
        box.setMaxLength(100);
        box.setValue(value);
        box.setResponder(changed);
        controls.add(new Placed(addRenderableWidget(box), y));
        y += 26;
        return box;
    }

    private Button row(String label, Button.OnPress action) {

        var button = new WorkbenchButton(Component.literal(label), action, panelX, 32 + y, panelWidth - 8,
            20);
        button.setTooltip(Tooltip.create(Component.literal(label)));
        controls.add(new Placed(addRenderableWidget(button), y));
        y += 26;
        return button;
    }

    private void position() {

        for (Placed placed : controls) {
            var widget = placed.widget();
            widget.setY(32 + placed.row() - scroll.value());
            widget.visible = widget.getY() >= 32 && widget.getBottom() <= bottom;
            if (!widget.visible && widget.isFocused()) {
                setFocused(null);
            }
        }
    }

    private void roots(Button button) {

        model.variant(model.variant().roots(model.variant().roots() == null ? RootedTreeSettings.defaults() : null));
        invalid.clear();
        status = "Settings changed; press Preview to regenerate.";
        rebuildWidgets();
    }

    private void leaves(Button button) {

        model.variant(model.variant().leaves(!model.variant().leaves()));
        status = "Settings changed; press Preview to regenerate.";
        rebuildWidgets();
    }

    private void resetSettings(Button button) {

        model.variant(TreeBrushSettings.Variant.defaults(model.variant().generator()).weight(model.variant().weight()));
        invalid.clear();
        status = "Defaults restored; press Preview to regenerate.";
        rebuildWidgets();
    }

    private void saveNames(Button button) {

        try {
            TreeNameAuthoring.save(minecraft.gameDirectory.toPath(), model.variant().generator(),
                new TreeNames.Names(primary, friendly));
            status = "Shared names saved to RTG source defaults.";
        }
        catch (Exception exception) {
            status = "Names not saved: " + exception.getMessage();
        }
    }

    private void nextSeed(Button button) {

        try {
            seedText = Long.toString(Long.parseLong(seedText) + 1);
            rebuildWidgets();
            preview(null);
        }
        catch (NumberFormatException exception) {
            status = "Enter a whole-number seed.";
        }
    }

    private void preview(Button button) {

        if (capture != null || !invalid.isEmpty() || invalidSample) {
            return;
        }

        try {
            var server = WorkbenchWorldAccess.requireLocal(minecraft);
            if (minecraft.player == null || WorldRegeneration.busy()) {
                throw new IllegalStateException("Wait until world regeneration finishes");
            }

            long seed = Long.parseLong(seedText);
            capturedSampleSize = model.sampleSize(seed);
            capturedSeed = seed;
            revision++;
            preparation = null;
            prepared = null;
            release();
            models = minecraft.getModelManager().getBlockStateModelSet();
            capturedVariant = model.variant();
            capture = server.submit(
                new Capture(server.overworld(), minecraft.player.blockPosition(), capturedVariant, capturedSampleSize,
                    seed));
            status = "Capturing specimen...";
            rebuildWidgets();
        }
        catch (RuntimeException exception) {
            status = "Preview unavailable: " + exception.getMessage();
        }
    }

    private void use(Button button) {

        if (invalid.isEmpty() && apply.test(model.variant())) {
            onClose();
        }
        else {
            status = "Settings could not be applied; check the draft and original recipe.";
        }
    }

    private void back(Button button) {

        onClose();
    }

    private void resetView(Button button) {

        yaw = Math.PI / 4;
        pitch = Math.asin(.4);
        zoom = 1;
        panX = 0;
        panY = 0;
        cameraDirty = true;
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void tick() {

        super.tick();
        previewButton.active = capture == null && invalid.isEmpty() && !invalidSample;
        if (applyButton != null) {
            applyButton.active = invalid.isEmpty();
        }

        try {
            if (capture != null && capture.isDone()) {
                var snapshot = capture.join();
                preparation = new TreeSpecimenImage.Preparation(snapshot);
                status = snapshot.blocks().size() + " blocks | sample size "
                    + capturedSampleSize;
                if (!capturedVariant.equals(model.variant()) || invalidSample
                    || capturedSampleSize != model.sampleSize(capturedSeed)
                    || !seedText.equals(Long.toString(capturedSeed))) {
                    status = "Preview shows previous settings; press Preview to update.";
                }

                capture = null;
            }

            if (models != minecraft.getModelManager().getBlockStateModelSet()) {
                preparation = null;
                prepared = null;
                release();
                preview(null);
            }

            if (preparation != null && preparation.step(minecraft)) {
                prepared = preparation.finish();
                preparation = null;
                cameraDirty = true;
            }

            if (rendering != null && rendering.isDone()) {
                int[] pixels = rendering.join();
                rendering = null;
                if (renderingRevision == revision) {
                    release();
                    minecraft.getTextureManager().register(TEXTURE,
                        new DynamicTexture(TreeDetailScreen::textureName, TreeSpecimenImage.image(pixels, SIZE)));
                    texture = true;
                }
            }

            if (prepared != null && rendering == null && cameraDirty) {
                renderingRevision = revision;
                rendering = CompletableFuture.supplyAsync(new Raster(prepared, yaw, pitch, zoom, panX, panY), RENDERER);
                cameraDirty = false;
            }
        }
        catch (RuntimeException exception) {
            status = "Preview failed: " + exception.getMessage();
            capture = null;
            preparation = null;
            prepared = null;
            rendering = null;
        }
    }

    private static String textureName() {

        return "RTG tree details";
    }

    private boolean inPreview(double x, double y) {

        return x >= 8 && x < panelX - 8 && y >= 32 && y < height - 62;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (!(getFocused() instanceof EditBox) && WorkbenchClient.PANEL_KEY.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    public boolean previewReady() {

        return texture && capture == null && preparation == null && rendering == null && !cameraDirty;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (scroll.mouseClicked(event)) {
            position();
            return true;
        }

        if (inPreview(event.x(), event.y())) {
            setFocused(null);
            setDragging(true);
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (scroll.mouseDragged(event)) {
            position();
            return true;
        }

        if (isDragging() && inPreview(event.x(), event.y())) {
            if (event.button() == 0) {
                yaw -= dx * .015;
                pitch = Math.clamp(pitch + dy * .01, -.8, 1.3);
            }
            else {
                panX += dx / Math.max(1, panelX - 16);
                panY += dy / Math.max(1, height - 94);
            }

            cameraDirty = true;
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        setDragging(false);
        return scroll.mouseReleased(event) || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double yy, double sx, double sy) {

        if (inPreview(x, yy)) {
            zoom = Math.clamp(zoom * Math.pow(1.1, sy), .25, 5);
            cameraDirty = true;
            return true;
        }

        if (x >= panelX && yy >= 32 && yy < bottom) {
            scroll.scrollBy((int) (-sy * 28));
            position();
            return true;
        }

        return super.mouseScrolled(x, yy, sx, sy);
    }

    private void release() {

        if (texture) {
            minecraft.getTextureManager().release(TEXTURE);
            texture = false;
        }
    }

    @Override
    public void removed() {

        closed = true;
        release();
        // The server must finish cleanup even if the detail view closes during capture.
        capture = null;
        preparation = null;
        prepared = null;
        rendering = null;
        super.removed();
    }

    private String footerMessage() {

        if (getFocused() == seedField && seedField != null) {
            return "Seed: " + Long.MIN_VALUE + " to " + Long.MAX_VALUE;
        }

        if (sampleField != null && getFocused() == sampleField) {
            return "Sample size: " + model.variant().minHeight() + " to " + model.variant().maxHeight()
                + " (preview only)";
        }

        TreeDetailModel.Control control = ranges.get(getFocused());
        if (control != null) {
            return control.label + ": " + rangeNumber(model.minimum(control)) + " to "
                + rangeNumber(model.maximum(control));
        }

        return status;
    }

    private static String rangeNumber(double value) {

        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF141818);
        WorkbenchText.heading(g, font, TreeNames.label(model.variant().generator()), 10, 12, panelX - 20, 0xFFB8DB85);
        int side = Math.max(1, Math.min(panelX - 16, height - 126));
        int x = (panelX - side) / 2;
        if (texture && !closed) {
            g.blit(TEXTURE, x, 32, x + side, 32 + side, 0, 1, 0, 1);
        }

        int statusY = height - 60;
        int hintY = height - 88;
        for (var line : font.split(WorkbenchText.label("Drag: rotate | right drag: pan | wheel: zoom"), panelX - 20)) {
            g.text(font, line, 10, hintY, 0xFFBBC6C3, false);
            hintY += 10;
        }
        for (var line : font.split(WorkbenchText.label(footerMessage()), Math.max(20, panelX - 20))) {
            g.text(font, line, 10, statusY, 0xFFFFFFFF, false);
            statusY += 10;
            if (statusY > height - 30) {
                break;
            }
        }

        g.enableScissor(panelX, 32, width, bottom);
        for (Label label : labels) {
            g.text(font, WorkbenchText.label(label.text()), panelX, 32 + label.row() - scroll.value(), 0xFFBBC6C3,
                false);
        }

        g.disableScissor();
        scroll.render(g, mx, my);
        super.extractRenderState(g, mx, my, delta);
    }
}
