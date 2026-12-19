package com.whichonespink.rtg.workbench.editor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.pinklib.client.gui.PinkScrollbar;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter;
import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.colour.ColourPickerScreen;
import com.whichonespink.rtg.workbench.diagnostics.PerformanceDiagnostics;
import com.whichonespink.rtg.workbench.diagnostics.WorldReadoutScreen;
import com.whichonespink.rtg.workbench.editor.colour.ColourEditor;
import com.whichonespink.rtg.workbench.editor.colour.ColourEditorView;
import com.whichonespink.rtg.workbench.editor.decoration.DepositEditor;
import com.whichonespink.rtg.workbench.editor.decoration.InheritedDecorationEditor;
import com.whichonespink.rtg.workbench.editor.decoration.NativeDecorationEditorView;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditor;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditorView;
import com.whichonespink.rtg.workbench.editor.surface.SurfaceEditor;
import com.whichonespink.rtg.workbench.editor.surface.SurfaceEditorView;
import com.whichonespink.rtg.workbench.editor.terrain.TerrainEditor;
import com.whichonespink.rtg.workbench.editor.terrain.TerrainEditorView;
import com.whichonespink.rtg.workbench.map.BiomeMapScreen;
import com.whichonespink.rtg.workbench.nursery.TreeCatalogueScreen;
import com.whichonespink.rtg.workbench.pregeneration.PregenerationScreen;
import com.whichonespink.rtg.workbench.preview.TerrainPreviewScreen;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.waypoint.WaypointScreen;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Hosts the Workbench editors and owns their widgets, navigation and screen lifecycle.
 *
 * <p>Section editors describe controls through the view interfaces and update the shared
 * WorkbenchEditingSession. This screen keeps navigation and scroll positions across rebuilds,
 * supplies live biome information and opens the preview and authoring tools.</p>
 *
 * <p>The selected biome scopes editing rather than forcing that biome into the world.
 * Apply saves source defaults; Apply & Reload also regenerates the testing world. Unapplied edits stay in memory.</p>
 */
public final class WorkbenchScreen extends PinkScreen implements WorkbenchPanel, TerrainEditorView, SurfaceEditorView, ColourEditorView, RecipeEditorView, NativeDecorationEditorView {

    private static final int BG = 0xFF202720, NAV = 0xFF242B25, PANEL = 0xFF29302A, LINE = 0xFF535F4E,
        TEXT = 0xFFEFF2E7, MUTED = 0xFFB5C0AF, ACCENT = 0xFF9FBD80;

    private record Label(String text, int row, int colour) {

    }

    private record Placed(AbstractWidget widget, int row) {

    }

    private record Swatch(int row, int colour) {

    }

    private final List<Swatch> swatches = new ArrayList<>();

    private record NavHeading(String text, int y) {

    }

    private final List<NavHeading> navHeadings = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<Placed> controls = new ArrayList<>();
    private final Map<String, Integer> scrolls = new HashMap<>();
    private final List<Placed> recipeActions = new ArrayList<>();
    private final PinkScrollbar actionScrollbar = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private boolean recipeSidebar;
    private int actionX, actionWidth, actionY;
    private final List<Placed> navControls = new ArrayList<>();
    private final PinkScrollbar navScrollbar = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final PinkScrollbar scrollbar = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final WorkbenchEditingSession session = new WorkbenchEditingSession();
    private final WorldEditor worldEditor = new WorldEditor(session, this);
    private final TerrainEditor terrainEditor = new TerrainEditor(session, this);
    private final SurfaceEditor surfaceEditor = new SurfaceEditor(session, this);
    private final ColourEditor colourEditor = new ColourEditor(session, this);
    private final DepositEditor depositEditor = new DepositEditor(session, this);
    private final InheritedDecorationEditor inheritedEditor = new InheritedDecorationEditor(session, this);
    private final RegionalEditor regionalEditor = new RegionalEditor(session, this);
    private final RecipeEditor recipeEditor = new RecipeEditor(session, this);
    private boolean picker;
    private WorkbenchSection section = WorkbenchSection.MOUNTAINS;
    private String biome = "forest";
    private int left, top, pw, ph, nav, x, w, y, bodyTop, bodyBottom, footer;
    private Button apply, reload;

    public WorkbenchScreen() {

        super(Component.literal("RTG Workbench"), null);
        var view = WorkbenchPreferences.read();
        session.restoreSelections(view.recipeVariants());
        biome = view.selectedBiome();
        section = WorkbenchSection.valueOf(view.selectedSection()).editorSection();
    }

    private void saveView() {

        try {
            WorkbenchPreferences.save(biome, section);
            if (session.error().startsWith("Could not save Workbench view:")) {
                session.error("");
            }
        }
        catch (IOException e) {
            Rtg.LOGGER.warn("Could not save Workbench view", e);
            session.error("Could not save Workbench view: " + e.getMessage());
        }
    }

    public WorkbenchSection section() {

        return section;
    }

    @Override
    public void select(WorkbenchSection value) {

        go(value);
    }

    private String route() {

        if (picker) {
            return "picker";
        }

        String route = surfaceEditor.pickerRoute() + "/" + section + "/" + surfaceEditor.ruleRoute()
            + "/" + biome + "/" + recipeEditor.selectionRoute() + "/" + worldEditor.pickingBiome()
            + "/" + recipeEditor.brushRoute();
        if (section == WorkbenchSection.TERRAIN) {
            route += "/" + terrainEditor.paletteRoute();
        }

        if (section == WorkbenchSection.SIMPLEX) {
            route += "/" + terrainEditor.selectedFamily();
        }

        if (section == WorkbenchSection.REGIONS) {
            route += "/" + regionalEditor.route();
        }

        return route;
    }

    @Override
    public void remember() {

        scrolls.put(route(), scrollbar.value());
    }

    private void go(WorkbenchSection value) {

        remember();
        if (value == WorkbenchSection.TREE_NURSERY) {
            open(new TreeCatalogueScreen(this));
            return;
        }

        section = value;
        depositEditor.resetNavigation();
        recipeEditor.resetGroundNavigation();
        surfaceEditor.resetNavigation();
        terrainEditor.resetNavigation();
        saveView();
        picker = false;
        worldEditor.closePicker();
        regionalEditor.resetNavigation();
        recipeEditor.resetNavigation();
        rebuildWidgets();
        for (var p : navControls) {
            if (p.widget instanceof PanelButton b && b.selected.getAsBoolean()) {
                if (p.row < navScrollbar.value() || top + 40 + p.row - navScrollbar.value() + 20 > footer - 4) {
                    navScrollbar.setValue(Math.max(0, p.row - 23));
                    positionNav();
                }

                break;
            }
        }
    }

    private boolean save() {

        return session.save();
    }

    @Override
    protected void init() {

        if (session.needsLoad()) {
            var server = minecraft.getSingleplayerServer();
            if (session.draft() == null && server != null) {
                GenerationSettingsStore.discardIfClean(server.overworld().getSeed());
            }

            session.load(server);
        }

        recipeActions.clear();
        recipeSidebar = false;
        actionY = 0;
        labels.clear();
        controls.clear();
        navControls.clear();
        navHeadings.clear();
        swatches.clear();
        pw = Math.min(900, width - 12);
        ph = height - 12;
        left = width - pw - 6;
        top = 6;
        nav = pw < 440 ? 105 : 130;
        footer = top + ph - 46;
        bodyTop = top + 62;
        bodyBottom = footer - 6;
        x = left + nav + 14;
        w = pw - nav - 30;
        y = 0;
        recipeSidebar = section == WorkbenchSection.DECORATIONS && !picker;
        if (recipeSidebar) {
            actionWidth = Math.min(136, Math.max(96, w / 3));
            actionX = x + w - actionWidth;
            w -= actionWidth + 20;
        }

        button(name(biome) + " v", left + pw - Math.min(220, pw / 2) - 10, top + 9, Math.min(220, pw / 2), () -> {
            remember();
            picker = !picker;
            rebuildWidgets();
        })
            .setTooltip(
                Tooltip.create(Component.literal("Choose a biome to edit. This does not force a single-biome world.")));
        int ny = 0;
        navHeadings.add(new NavHeading("GLOBAL", ny));
        ny += 13;
        for (var s : WorkbenchSection.values()) {
            if (s == WorkbenchSection.TREES || s == WorkbenchSection.FLORA || s == WorkbenchSection.OTHER) {
                continue;
            }

            if (s == WorkbenchSection.PLACEMENT || s == WorkbenchSection.TOOLS) {
                navHeadings.add(new NavHeading(s == WorkbenchSection.PLACEMENT ? "BIOME" : "SESSION", ny));
                ny += 13;
            }

            var button = button(s.label,
                left + 6, top + 40 + ny, nav - 17, () -> go(s));
            button.setTooltip(Tooltip.create(Component.literal(s.label)));
            button.selected = () -> section == s && !picker;
            navControls.add(new Placed(button, ny));
            ny += 23;
        }

        navScrollbar.configure(left + nav - 6, top + 40, footer - top - 44, footer - top - 44, ny);
        positionNav();
        if (picker) {
            heading("Choose biome");
            note("Editor selection only; RTG keeps generating its full biome roster.");
            for (String id : availableBiomeIds()) {
                row(name(id), () -> {
                    remember();
                    biome = id;
                    depositEditor.resetNavigation();
                    surfaceEditor.resetNavigation();
                    terrainEditor.resetNavigation();
                    saveView();
                    picker = false;
                    worldEditor.closePicker();
                    regionalEditor.resetNavigation();
                    recipeEditor.resetNavigation();
                    rebuildWidgets();
                });
            }
        }
        else {
            switch (section) {
                case WORLD -> worldEditor.build();
                case TREE_NURSERY -> row("Open tree nursery", this::openTreeNursery);
                case BIOME_MAP -> {
                    heading("Biome map");
                    note(
                        "Scout applied biome placement without generating chunks. Click a destination and teleport at Y300.");
                    row("Open biome map", () -> open(new BiomeMapScreen(this)));
                }

                case REGIONS -> regionalEditor.build();
                case DECORATIONS -> recipeEditor.build();
                case INHERITED -> inheritedEditor.build();
                case DEPOSITS -> depositEditor.build();
                case TERRAIN -> terrainEditor.build();
                case SIMPLEX -> terrainEditor.buildSimplex();
                case MOUNTAINS -> surfaceEditor.buildDefaults();
                case SURFACE -> surfaceEditor.buildBiome();
                case GLOBAL_COLOURS, COLOURS -> colourEditor.build();
                case PLACEMENT, TREES, FLORA, FAUNA, OTHER -> biomeControls();
                case TOOLS -> tools();
                case WAYPOINTS -> {
                    heading("Waypoints");
                    note("Bookmark positions and facing directions for repeatable comparisons.");
                    row("Open waypoint manager", () -> open(new WaypointScreen(this)));
                }
            }
        }

        scrollbar.configure(recipeSidebar ? x + w + 2 : left + pw - 10, bodyTop, Math.max(20, bodyBottom - bodyTop),
            Math.max(20, bodyBottom - bodyTop), y + 4);
        scrollbar.setValue(scrolls.getOrDefault(route(), 0));
        position();
        if (recipeSidebar) {
            actionScrollbar.configure(left + pw - 10, bodyTop, Math.max(20, bodyBottom - bodyTop),
                Math.max(20, bodyBottom - bodyTop), actionY);
            positionActions();
        }

        button("Close", left + pw - 60, footer + 20, 50, this::onClose);
        reload = button("Apply & Reload", left + pw - 199, footer + 20, 132, this::applySettings);
        apply = button("Apply", left + pw - 266, footer + 20, 60, this::saveSettings);
    }

    @Override
    public void rebuildEditor() {

        rebuildWidgets();
    }

    @Override
    public void openTerrainPreview() {

        open(new TerrainPreviewScreen(this));
    }

    @Override
    public void openPregeneration() {

        open(new PregenerationScreen(this));
    }

    @Override
    public void worldBiomeSelected(String id) {

        biome = id;
        surfaceEditor.resetNavigation();
        terrainEditor.resetNavigation();
        saveView();
    }

    @Override
    public String selectedBiome() {

        return biome;
    }

    @Override
    public void search(String value, String hint, Consumer<String> change) {

        var search = place(new EditBox(font, x, bodyTop + y, w, 20, Component.literal("Search blocks")), y);
        search.setMaxLength(128);
        search.setValue(value);
        search.setHint(Component.literal(hint));
        search.setResponder(change);
        y += 27;
    }

    @Override
    public Boolean waterPreserved(String key, boolean bed) {

        var server = minecraft.getSingleplayerServer();
        if (server != null) {
            var holder = server.registryAccess().lookupOrThrow(Registries.BIOME).get(
                ResourceKey.create(Registries.BIOME,
                    Identifier.parse(key)));
            return holder.map(
                h -> h.is(bed ? WaterSurfacePainter.PRESERVE_BEDS : WaterSurfacePainter.PRESERVE_BANKS)).orElse(false);
        }

        return null;
    }

    @Override
    public List<String> availableBiomeIds() {

        var ids = new TreeSet<String>();
        ids.addAll(BiomeRelationships.defaults().group("catalogue"));
        var server = minecraft.getSingleplayerServer();
        if (server != null) {
            for (var holder : server.overworld().getChunkSource().getGenerator().getBiomeSource().possibleBiomes()) {
                if (holder.unwrapKey().isPresent()) {
                    String id = holder.unwrapKey().orElseThrow().identifier().toString();
                    ids.add(id.replace("minecraft:", ""));
                }
            }
        }

        return new ArrayList<>(ids);
    }

    @Override
    public int nativeWater(String biome) {

        var server = minecraft.getSingleplayerServer();
        if (server != null) {
            var live = server.registryAccess().lookupOrThrow(Registries.BIOME).getValue(Identifier.parse(biome));
            if (live != null) {
                return BiomeColours.baseEffects(live).waterColor();
            }
        }

        return -1;
    }

    @Override
    public void colourLabel(String label, String effective) {

        labels.add(new Label(label, y, TEXT));
        if (effective != null) {
            swatches.add(new Swatch(y, Integer.parseInt(effective.substring(1), 16)));
        }

        y += 13;
    }

    @Override
    public Supplier<String> colourInput(String label, String own, Consumer<String> change, Runnable inherit) {

        var box = place(new EditBox(font, x, bodyTop + y, Math.max(45, w - 142), 20,
            Component.literal(label + " hex colour")), y);
        box.setMaxLength(7);
        box.setValue(own == null ? "" : own);
        box.setHint(Component.literal("#RRGGBB"));
        var set = place(new PanelButton("Set", x + w - 136, bodyTop + y, 42, () -> {
            if (ColourEditor.validHex(box.getValue())) {
                change.accept(box.getValue());
            }
        }), y);
        set.active = ColourEditor.validHex(box.getValue());
        box.setResponder(value -> set.active = ColourEditor.validHex(value));
        place(new PanelButton("Inherit", x + w - 88, bodyTop + y, 88, inherit), y);
        y += 24;
        return box::getValue;
    }

    @Override
    public void openColourPicker(String label, String initial, Consumer<String> accept) {

        minecraft.gui.setScreen(new ColourPickerScreen(this, label, initial, accept));
    }

    @Override
    public List<NativeDecorationEditorView.Feature> nativeFeatures() {

        var features = new ArrayList<NativeDecorationEditorView.Feature>();
        var registry = minecraft.getSingleplayerServer().registryAccess().lookupOrThrow(Registries.BIOME);
        var live = registry.getValue(Identifier.parse(BiomeIds.canonical(biome)));
        if (live != null) {
            var steps = live.getGenerationSettings().features();
            for (int stage = 0; stage < steps.size(); stage++) {
                for (var holder : steps.get(stage)) {
                    String id = holder.unwrapKey().map(key -> key.identifier().toString()).orElse(null);
                    boolean ore = holder.value().feature().value().config() instanceof OreConfiguration;
                    features.add(new NativeDecorationEditorView.Feature(id, stage, ore));
                }
            }
        }

        return features;
    }

    @Override
    public void depositHeight(boolean minimum, int value, Consumer<String> change) {

        labels.add(new Label(minimum ? "Minimum Y (inclusive)" : "Maximum Y (inclusive)", y, TEXT));
        y += 12;
        var input = place(new EditBox(font, x, bodyTop + y, Math.max(60, w - 94), 20, Component.literal("Y level")), y);
        input.setValue(Integer.toString(value));
        place(new PanelButton("Set", x + w - 86, bodyTop + y, 86, () -> {
            try {
                change.accept(input.getValue());
            }
            catch (IllegalArgumentException e) {
                input.setTooltip(
                    Tooltip.create(Component.literal("Use -64 to 319, with minimum no greater than maximum.")));
                input.setTextColor(0xFFFF8585);
            }
        }), y);
        y += 31;
    }

    @Override
    public void recipeAction(String title, boolean enabled, Runnable action) {

        var b = button(title, actionX, bodyTop + actionY, actionWidth, action);
        b.active = enabled;
        b.setTooltip(Tooltip.create(Component.literal(title)));
        recipeActions.add(new Placed(b, actionY));
        actionY += 24;
    }

    @Override
    public void resetRecipeScroll() {

        actionScrollbar.setValue(0);
    }

    @Override
    public void selectableRow(String title, String tooltip, BooleanSupplier selected, Runnable action) {

        var button = place(new PanelButton(title, x, bodyTop + y, w, action), y);
        button.selected = selected;
        button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        y += 27;
    }

    @Override
    public Supplier<String> textInput(String label, String value, int maxLength, String hint, Consumer<String> change) {

        var input = place(new EditBox(font, x, bodyTop + y, w, 20, Component.literal(label)), y);
        input.setMaxLength(maxLength);
        input.setValue(value);
        if (hint != null) {
            input.setHint(Component.literal(hint));
        }

        if (change != null) {
            input.setResponder(change);
        }

        y += 27;
        return input::getValue;
    }

    private void biomeControls() {

        if (section == WorkbenchSection.FAUNA) {
            note("This biome uses its native mob list. Per-mob controls are not implemented yet.");
            return;
        }

        note(
            "Biome placement follows the shared RTG rules. Use Recipe to build this biome's decoration, and Inherited to control its native features.");
        row("Open recipe", () -> go(WorkbenchSection.DECORATIONS));
        row("Open inherited features", () -> go(WorkbenchSection.INHERITED));
    }

    private void tools() {

        heading("Performance");
        Checkbox diagnostics = Checkbox.builder(Component.literal("Performance diagnostics"), font)
            .pos(x, bodyTop + y).maxWidth(w).selected(PerformanceDiagnostics.requested())
            .onValueChange(this::performanceDiagnosticsChanged).build();
        place(diagnostics, y);
        y += diagnostics.getHeight() + 7;
        note("Requires a full game restart. Saves automatically. Records performance data, not world settings.");
        note(PerformanceDiagnostics.enabled() ? "Active this launch: on" : "Active this launch: off");
        heading("World & session");
        note("Edits start from source defaults and stay in memory until Apply.");
        row("Open generation readout", () -> open(new WorldReadoutScreen(this)));
        note(
            "Apply & Reload saves source defaults and deletes every Overworld chunk in this disposable development world. Your exit position and facing are retained.");
        note("Tree testing: create a new world with world type RTG Tree Nursery, then press W for its tree controls.");
        /*heading("Terrain presets");
        note("Preset changes replace terrain controls, preserving recipes, mountain surface and colour settings.");
        row("Complete", () -> preset(GenerationSettings.completePreset()));
        row("Profiles", () -> preset(GenerationSettings.profilesPreset()));
        row("Base terrain", () -> preset(GenerationSettings.customTerrainPreset()));
        row("Rolling hills", () -> preset(GenerationSettings.rollingHills()));
        row("Restore vanilla baseline", () -> preset(GenerationSettings.defaults()));*/
    }

    private void performanceDiagnosticsChanged(Checkbox checkbox, boolean enabled) {

        try {
            PerformanceDiagnostics.save(enabled);
            if (session.error().startsWith("Could not save performance diagnostics:")) {
                session.error("");
            }
        }
        catch (IOException exception) {
            session.error("Could not save performance diagnostics: " + exception.getMessage());
            Rtg.LOGGER.warn("Could not save performance diagnostics", exception);
        }

        rebuildWidgets();
    }

    private void preset(GenerationSettings value) {

        session.preset(value);
        rebuildWidgets();
    }

    private void openTreeNursery() {

        open(new TreeCatalogueScreen(this));
    }

    @Override
    public void openTreeCatalogue(TreeBrushSettings.Variant selected, Predicate<TreeBrushSettings.Variant> choice,
                                  Runnable cancel) {

        if (save()) {
            // Picker callbacks edit this session directly; reloading would discard their changes.
            minecraft.gui.setScreen(new TreeCatalogueScreen(this, selected, choice, cancel));
        }
        else {
            cancel.run();
        }
    }

    private void open(Screen screen) {

        if (save()) {
            session.returning();
            minecraft.gui.setScreen(screen);
        }
    }

    @Override
    public void number(String label, double value, double min, double max, String help, DoubleConsumer change,
                       DoubleFunction<String> format, Runnable reset) {

        labels.add(new Label(label, y, TEXT));
        y += 12;
        var slider = place(
            new AbstractSliderButton(x, bodyTop + y, w - 32, 20, Component.empty(), (value - min) / (max - min)) {
                {
                    updateMessage();
                }

                private double amount() {

                    return Math.round((min + this.value * (max - min)) * 100) / 100.0;
                }

                protected void updateMessage() {

                    setMessage(Component.literal(format.apply(amount())));
                }

                protected void applyValue() {

                    change.accept(amount());
                }
            }, y);
        slider.setTooltip(Tooltip.create(Component.literal(help)));
        var r = place(new PanelButton("R", x + w - 26, bodyTop + y, 26, () -> {
            reset.run();
            rebuildWidgets();
        }), y);
        r.setTooltip(Tooltip.create(Component.literal("Restore " + label)));
        y += 31;
    }

    @Override
    public void heading(String text) {

        labels.add(new Label(text, y, TEXT));
        y += 20;
    }

    @Override
    public void note(String text) {

        for (var line : font.split(Component.literal(text), Math.max(40, w))) {
            var s = new StringBuilder();
            line.accept((i, style, c) -> {
                s.appendCodePoint(c);
                return true;
            });
            labels.add(new Label(s.toString(), y, MUTED));
            y += 12;
        }

        y += 6;
    }

    @Override
    public void materialRow(String title, boolean enabled, String tooltip, Runnable action) {

        var button = place(new PanelButton(title, x, bodyTop + y, w, action), y);
        button.active = enabled;
        if (!tooltip.isEmpty()) {
            button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        }

        y += 27;
    }

    @Override
    public void row(String title, Runnable action) {

        place(new PanelButton(title, x, bodyTop + y, w, action), y);
        y += 27;
    }

    private <T extends AbstractWidget> T place(T widget, int row) {

        controls.add(new Placed(widget, row));
        return addRenderableWidget(widget);
    }

    private PanelButton button(String text, int x, int y, int width, Runnable run) {

        return addRenderableWidget(new PanelButton(text, x, y, width, run));
    }

    private void positionNav() {

        for (var p : navControls) {
            p.widget.setY(top + 40 + p.row - navScrollbar.value());
            p.widget.visible = p.widget.getY() >= top + 40 && p.widget.getBottom() <= footer - 4;
        }
    }

    private void positionActions() {

        for (var p : recipeActions) {
            p.widget.setY(bodyTop + p.row - actionScrollbar.value());
            p.widget.visible = p.widget.getY() >= bodyTop && p.widget.getBottom() <= bodyBottom;
            if (!p.widget.visible && p.widget.isFocused()) {
                setFocused(null);
            }
        }
    }

    private void position() {

        for (var p : controls) {
            p.widget.setY(bodyTop + p.row - scrollbar.value());
            p.widget.visible = p.widget.getY() >= bodyTop && p.widget.getBottom() <= bodyBottom;
            if (!p.widget.visible && p.widget.isFocused()) {
                setFocused(null);
            }
        }

        scrolls.put(route(), scrollbar.value());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {

        if (mx >= left && mx < left + nav && my >= top + 40 && my < footer) {
            navScrollbar.scrollBy((int) (-sy * 28));
            positionNav();
            return true;
        }

        if (recipeSidebar && mx >= actionX && my >= bodyTop && my < bodyBottom) {
            actionScrollbar.scrollBy((int) (-sy * 28));
            positionActions();
            return true;
        }

        if (mx >= x && my >= bodyTop && my < bodyBottom) {
            scrollbar.scrollBy((int) (-sy * 28));
            position();
            return true;
        }

        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {

        if (recipeSidebar && actionScrollbar.mouseClicked(e)) {
            positionActions();
            return true;
        }

        if (navScrollbar.mouseClicked(e)) {
            positionNav();
            return true;
        }

        if (scrollbar.mouseClicked(e)) {
            position();
            return true;
        }

        return super.mouseClicked(e, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {

        if (recipeSidebar && actionScrollbar.mouseDragged(e)) {
            positionActions();
            return true;
        }

        if (navScrollbar.mouseDragged(e)) {
            positionNav();
            return true;
        }

        if (scrollbar.mouseDragged(e)) {
            position();
            return true;
        }

        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {

        return (recipeSidebar && actionScrollbar.mouseReleased(e)) || navScrollbar.mouseReleased(
            e) || scrollbar.mouseReleased(e) || super.mouseReleased(e);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {

        if (e.key() == 256 && picker) {
            picker = false;
            rebuildWidgets();
            return true;
        }

        if (e.key() == 266 || e.key() == 267) {
            scrollbar.scrollBy((e.key() == 266 ? -1 : 1) * (bodyBottom - bodyTop - 20));
            position();
            return true;
        }

        if (getFocused() instanceof EditBox) {
            return super.keyPressed(e);
        }

        if (WorkbenchClient.PANEL_KEY != null && WorkbenchClient.PANEL_KEY.matches(e)) {
            onClose();
            return true;
        }

        return super.keyPressed(e);
    }

    @Override
    public void tick() {

        super.tick();
        session.autosave();
    }

    @Override
    public void onClose() {

        if (!session.readable()) {
            super.onClose();
            return;
        }

        if (GenerationSettingsStore.changed(session.seed(), session.draft())) {
            minecraft.gui.setScreen(new UnappliedChangesScreen(this, this::saveAndClose, this::discardAndClose));
        }
        else {
            discardAndClose();
        }
    }

    public JsonObject diagnosticView() {

        var o = new JsonObject();
        o.addProperty("section", section.name());
        o.addProperty("selected_biome", biome);
        o.add("draft", new Gson().toJsonTree(session.draft()));
        return o;
    }

    public static String name(String id) {

        var out = new StringBuilder();
        for (String s : id.split("_")) {
            if (!out.isEmpty()) {
                out.append(' ');
            }

            out.append(Character.toUpperCase(s.charAt(0))).append(s.substring(1));
        }

        return out.toString();
    }

    private String sectionHeading() {

        if (picker) {
            return "Choose biome";
        }

        String scope;
        if (section == WorkbenchSection.WORLD || section == WorkbenchSection.TERRAIN
            || section == WorkbenchSection.MOUNTAINS || section == WorkbenchSection.GLOBAL_COLOURS
        ) {
            scope = "Global";
        }
        else if (section == WorkbenchSection.TOOLS || section == WorkbenchSection.WAYPOINTS) {
            scope = "Session";
        }
        else {
            scope = name(biome);
        }

        return section.label + " / " + scope;
    }

    private String statusText() {

        if (!session.error().isEmpty()) {
            return session.error();
        }

        String status;
        if (GenerationSettingsStore.changed(session.seed(), session.draft())) {
            status = "Unapplied edits";
        }
        else if (session.draft().equals(session.applied())) {
            status = "Applied";
        }
        else {
            status = "Changes saved. Reload to update the world.";
        }

        return status;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {

        g.fill(left, top, left + pw, top + ph, BG);
        g.outline(left, top, pw, ph, LINE);
        g.fill(left + 1, top + 37, left + nav, footer, NAV);
        g.fill(left + nav + 1, top + 37, left + pw - 1, footer, PANEL);
        g.fill(left + 1, footer, left + pw - 1, top + ph - 1, NAV);
        g.fill(left, footer, left + pw, footer + 1, LINE);
        g.enableScissor(left, top + 40, left + nav, footer - 4);
        for (var n : navHeadings) {
            g.text(font, n.text, left + 8, top + 40 + n.y - navScrollbar.value(), MUTED, false);
        }

        g.disableScissor();
        navScrollbar.render(g, mx, my);
        g.text(font, "RTG", left + 10, top + 9, TEXT, false);
        g.text(font, "World Workbench", left + 10, top + 23, MUTED, false);
        g.text(font, font.plainSubstrByWidth(
            sectionHeading(), w), x, top + 45, ACCENT, false);
        g.enableScissor(x, bodyTop, x + w, bodyBottom);
        for (var l : labels) {
            g.text(font, font.plainSubstrByWidth(l.text, w), x, bodyTop + l.row - scrollbar.value(), l.colour, false);
        }

        for (var swatch : swatches) {
            g.fill(x + w - 18, bodyTop + swatch.row - scrollbar.value(), x + w - 2,
                bodyTop + swatch.row + 10 - scrollbar.value(), 0xFF000000 | swatch.colour);
        }

        g.disableScissor();
        scrollbar.render(g, mx, my);
        if (recipeSidebar) {
            g.fill(actionX - 6, top + 40, actionX - 5, bodyBottom, LINE);
            g.text(font, "Actions", actionX, top + 45, ACCENT, false);
            actionScrollbar.render(g, mx, my);
        }

        String status = statusText();
        g.text(font, font.plainSubstrByWidth(status, pw - 20), left + 10, footer + 6,
            session.error().isEmpty() ? MUTED : 0xFFFF8585, false);
        reload.active = session.readable() && !WorldRegeneration.busy();
        apply.active = reload.active && GenerationSettingsStore.changed(session.seed(), session.draft());
        super.extractRenderState(g, mx, my, dt);
    }

    private static final class PanelButton extends Button {

        BooleanSupplier selected = () -> false;

        PanelButton(String s, int x, int y, int w, Runnable run) {

            super(x, y, w, 20, Component.literal(s), b -> run.run(), DEFAULT_NARRATION);
        }

        @Override
        public void extractContents(GuiGraphicsExtractor g, int mx, int my, float dt) {

            int bg;
            if (selected.getAsBoolean()) {
                bg = 0xFF4C6439;
            }
            else if (isHoveredOrFocused()) {
                bg = 0xFF4C5946;
            }
            else {
                bg = 0xFF3C4938;
            }

            g.fill(getX(), getY(), getRight(), getBottom(), active ? bg : NAV);
            g.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? ACCENT : LINE);
            var f = Minecraft.getInstance().font;
            String text = f.plainSubstrByWidth(getMessage().getString(), getWidth() - 8);
            g.text(f, text, getX() + (getWidth() - f.width(text)) / 2, getY() + (getHeight() - 8) / 2,
                active ? TEXT : MUTED, false);
        }
    }

    private boolean saveSettings() {

        if (!save()) {
            return false;
        }

        try {
            GenerationSettingsStore.apply(session.seed(), session.draft());
            return true;
        }
        catch (Exception e) {
            session.error("Apply failed: " + e.getMessage());
            return false;
        }
    }

    private void saveAndClose() {

        minecraft.gui.setScreen(this);
        if (saveSettings()) {
            discardAndClose();
        }
    }

    private void applySettings() {

        minecraft.gui.setScreen(this);
        if (save() && WorldRegeneration.request(minecraft, session.draft()) == 0) {
            session.error("Apply failed; see chat. If source was saved, its changes remain available in Git.");
        }
    }

    private void discardAndClose() {

        GenerationSettingsStore.discard(session.seed());
        session.returning();
        super.onClose();
    }

}
