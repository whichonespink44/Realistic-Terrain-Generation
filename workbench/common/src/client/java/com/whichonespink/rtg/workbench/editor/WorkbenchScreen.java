package com.whichonespink.rtg.workbench.editor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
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
import com.whichonespink.rtg.region.RegionVariant;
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
import com.whichonespink.rtg.workbench.ui.SelectorButton;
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

    private static final int BG = 0xFF141818, NAV = 0xFF1A1F1F, PANEL = 0xFF1E2323, LINE = 0xFF404947,
        TEXT = 0xFFEEF2ED, MUTED = 0xFFB8C4C1, ACCENT = 0xFFB5D988, HEADER = 0xFF2B3432;

    private record Label(String text, int row, int colour, boolean heading) {

        Label(String text, int row, int colour) {

            this(text, row, colour, false);
        }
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
    private final Map<String, Integer> scrolls = new LinkedHashMap<>();
    private final List<Placed> sideControls = new ArrayList<>();
    private final PinkScrollbar actionScrollbar = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final List<AbstractWidget> inspectionLinks = new ArrayList<>();
    private final List<Identifier> recentBlocks = new ArrayList<>();
    private int inspectionStart;
    private final Map<String, String> inspectors = new LinkedHashMap<>();
    private boolean restoreLocation = true;
    private int navWidth;
    private int detailsWidth;
    private int divider;
    private boolean reviewing;
    private boolean discardConfirm;
    private GenerationSettings comparedDraft;
    private GenerationSettings comparedBaseline;
    private boolean dirty;
    private boolean reloadRequired;
    private GenerationSettings comparedApplied;
    private boolean sidePanel;
    private boolean refreshOrigins;
    private EditBox liveFilter;
    private boolean filtering;
    private String sideTitle;
    private final TreeSet<String> collapsed = new TreeSet<>();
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
    private BiomeDropdown dropdown;
    private SelectorButton biomeButton;
    private final List<Integer> groups = new ArrayList<>();
    private WorkbenchSection section = WorkbenchSection.MOUNTAINS;
    private String biome = "forest";
    private int left, top, pw, ph, nav, x, w, y, bodyTop, bodyBottom, footer;
    private Button apply, reload;

    public WorkbenchScreen() {

        super(Component.literal("RTG Workbench"), null);
        var view = WorkbenchPreferences.read();
        session.restoreSelections(view.recipeVariants());
        var layout = EditorPreferences.read();
        navWidth = layout.navigation();
        detailsWidth = layout.details();
        collapsed.addAll(layout.collapsed());
        scrolls.putAll(layout.scrolls());
        inspectors.putAll(layout.inspectors());
        session.targets().putAll(layout.targets());
        biome = view.selectedBiome();
        section = WorkbenchSection.valueOf(view.selectedSection()).editorSection();
    }

    private String location() {

        String id = BiomeIds.canonical(biome);
        String target = session.surfaceVariant(id) ? session.selectedVariant(id).id() : "base";
        return section + "/" + id + "/" + target;
    }

    private void rememberInspector() {

        if (!session.readable()) {
            return;
        }

        if (section == WorkbenchSection.SURFACE) {
            inspectors.put(location(), surfaceEditor.inspector());
        }
        else if (section == WorkbenchSection.DECORATIONS) {
            inspectors.put(location(), recipeEditor.inspector());
        }
    }

    private void restoreInspector() {

        if (session.readable() && restoreLocation) {
            restoreLocation = false;
            String value = inspectors.getOrDefault(location(), "");
            if (section == WorkbenchSection.SURFACE) {
                surfaceEditor.restoreInspector(value);
            }
            else if (section == WorkbenchSection.DECORATIONS) {
                recipeEditor.restoreInspector(value);
            }
        }
    }

    @Override
    public void removed() {

        rememberInspector();
        new EditorPreferences(navWidth, detailsWidth, collapsed, scrolls, session.targets(),
            inspectors).save();
        super.removed();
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

        if (reviewing) {
            return "Review changes";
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

        if (!reviewing) {
            rememberInspector();
        }

        restoreLocation = true;
        reviewing = false;
        section = value;
        depositEditor.resetNavigation();
        recipeEditor.resetGroundNavigation();
        surfaceEditor.resetNavigation();
        terrainEditor.resetNavigation();
        saveView();
        worldEditor.closePicker();
        regionalEditor.resetNavigation();
        recipeEditor.resetNavigation();
        rebuildWidgets();
        for (var p : navControls) {
            if (p.widget instanceof WorkbenchButton b && b.selected.getAsBoolean()) {
                if (p.row < navScrollbar.value() || top + 40 + p.row - navScrollbar.value() + 20 > footer - 4) {
                    navScrollbar.setValue(Math.max(0, p.row - 33));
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

        restoreInspector();
        dropdown = null;
        liveFilter = null;
        filtering = false;
        groups.clear();
        sideControls.clear();
        sidePanel = false;
        refreshOrigins = false;
        sideTitle = "Actions";
        actionY = 0;
        labels.clear();
        controls.clear();
        inspectionLinks.clear();
        navControls.clear();
        navHeadings.clear();
        swatches.clear();
        pw = width;
        ph = height;
        left = 0;
        top = 0;
        var layout = layout(!reviewing && section == WorkbenchSection.DECORATIONS);
        nav = layout.navigation();
        footer = ph - (pw >= 350 ? 46 : 50);
        bodyTop = 64;
        bodyBottom = footer - 6;
        x = nav + 18;
        w = layout.editor() - 8;
        y = 0;
        actionWidth = layout.actions();
        sidePanel = actionWidth > 0;
        actionX = x + w + 24;

        biomeButton = addRenderableWidget(new SelectorButton(WorkbenchText.label(name(biome)),
            pw - layout.biomeWidth() - 10, 9, layout.biomeWidth(), this::openDropdown));
        biomeButton.setTooltip(
            Tooltip.create(
                WorkbenchText.label(
                    "Choose a biome to edit. This leaves the distribution of biomes unchanged.")));
        navigation();

        if (reviewing) {
            buildReview();
        }
        else {
            buildSection();
        }

        placeFooter();
    }

    private WorkbenchLayout layout(boolean details) {

        return WorkbenchLayout.measure(width, details, navWidth, detailsWidth);
    }

    private final class Navigate implements Runnable {

        private final WorkbenchSection destination;

        Navigate(WorkbenchSection destination) {

            this.destination = destination;
        }

        boolean selected() {

            return !reviewing && section == destination;
        }

        @Override
        public void run() {

            go(destination);
        }
    }

    private void navigation() {

        int ny = 5;
        navHeadings.add(new NavHeading("Global", ny));
        ny += 28;
        for (var s : WorkbenchSection.values()) {
            if (s == WorkbenchSection.TREES || s == WorkbenchSection.FLORA || s == WorkbenchSection.OTHER) {
                continue;
            }

            if (s == WorkbenchSection.REGIONS || s == WorkbenchSection.TOOLS) {
                ny += 10;
                navHeadings.add(new NavHeading(s == WorkbenchSection.REGIONS ? "Biome" : "Session", ny));
                ny += 28;
            }

            String label = s.label;
            if (font.width(WorkbenchText.label(label)) > nav - 29) {
                label = switch (s) {
                    case REGIONS -> "Variants";
                    case MOUNTAINS -> "Surfaces";
                    case GLOBAL_COLOURS -> "Colours";
                    case COLOURS -> "Colours";
                    case DEPOSITS -> "Deposits";
                    case TREE_NURSERY -> "Nursery";
                    default -> label;
                };
            }

            var target = new Navigate(s);
            var button = button(label, 6, 40 + ny, nav - 17, target);
            button.setTooltip(Tooltip.create(WorkbenchText.label(s.label)));
            button.selected = target::selected;
            button.navigation = true;
            navControls.add(new Placed(button, ny));
            ny += 23;
        }

        navScrollbar.configure(left + nav - 6, top + 40, footer - top - 44, footer - top - 44, ny);
        positionNav();
    }

    private void placeFooter() {

        scrollbar.configure(sidePanel ? x + w + 10 : left + pw - 10, bodyTop, Math.max(20, bodyBottom - bodyTop),
            Math.max(20, bodyBottom - bodyTop), y + 10);
        scrollbar.setValue(scrolls.getOrDefault(route(), 0));
        position();
        if (sidePanel) {
            actionScrollbar.configure(left + pw - 10, bodyTop, Math.max(20, bodyBottom - bodyTop),
                Math.max(20, bodyBottom - bodyTop), actionY);
            positionActions();
        }

        if (pw >= 350) {
            button(reviewing ? "Back" : "Review", pw - 334, footer + 20, 62, this::toggleReview);
        }
        else {
            button(reviewing ? "Back" : "Review", pw - 72, footer + 1, 62, this::toggleReview);
        }
        button("Close", left + pw - 60, ph - 26, 50, this::onClose);
        reload = button("Apply & Reload", left + pw - 199, ph - 26, 132, this::applySettings);
        apply = button("Apply", left + pw - 266, ph - 26, 60, this::saveSettings);
    }

    private void buildSection() {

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
            case DECORATIONS, TREES, FLORA, OTHER -> recipeEditor.build();
            case INHERITED -> inheritedEditor.build();
            case DEPOSITS -> depositEditor.build();
            case TERRAIN -> terrainEditor.build();
            case SIMPLEX -> terrainEditor.buildSimplex();
            case MOUNTAINS -> surfaceEditor.buildDefaults();
            case SURFACE -> surfaceEditor.buildBiome();
            case GLOBAL_COLOURS, COLOURS -> colourEditor.build();
            case FAUNA -> {
                heading("Animal spawning");
                note("This biome uses its native mob list. Per-mob controls are not implemented yet.");
            }
            case TOOLS -> tools();
            case WAYPOINTS -> {
                heading("Waypoints");
                note("Bookmark positions and facing directions for repeatable comparisons.");
                row("Open waypoint manager", () -> open(new WaypointScreen(this)));
            }
        }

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

    private final class FilterChange implements Consumer<String> {

        private final Consumer<String> change;

        FilterChange(Consumer<String> change) {

            this.change = change;
        }

        @Override
        public void accept(String text) {

            change.accept(text);
            filtering = true;
        }
    }

    @Override
    public void filter(String value, String hint, Consumer<String> change) {

        liveFilter = place(new WorkbenchField(font, x, bodyTop + y, w, 20, WorkbenchText.label(hint)), y);
        liveFilter.setMaxLength(128);
        liveFilter.setValue(value);
        liveFilter.setHint(WorkbenchText.label(hint));
        liveFilter.setResponder(new FilterChange(change));
        y += 27;
    }

    @Override
    public void search(String value, String hint, Consumer<String> change) {

        filter(value, hint, change);
        if (hint.toLowerCase(java.util.Locale.ROOT).contains("block")) {
            recentSearch();
        }
    }

    private void recentSearch() {

        liveFilter.setTooltip(
            Tooltip.create(WorkbenchText.label("Search by name or type a mod ID followed by a colon.")));
        int count = Math.min(recentBlocks.size(), w / 24);
        if (count == 0) {
            return;
        }

        for (int i = 0; i < count; i++) {
            var id = recentBlocks.get(i);
            var shortcut = new WorkbenchButton("", x + i * 24, bodyTop + y, 22, new FindMaterial(id));
            shortcut.blockIcon(id);
            shortcut.setTooltip(Tooltip.create(WorkbenchText.label("Find recent block / " + id)));
            place(shortcut, y);
        }

        y += 26;
    }

    private final class FindMaterial implements Runnable {

        private final Identifier id;

        FindMaterial(Identifier id) {

            this.id = id;
        }

        @Override
        public void run() {

            liveFilter.setValue(id.toString());
        }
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

        var box = place(new WorkbenchField(font, x, bodyTop + y, Math.max(45, w - 142), 20,
            Component.literal(label + " hex colour")), y);
        box.setMaxLength(7);
        box.setValue(own == null ? "" : own);
        box.setHint(Component.literal("#RRGGBB"));
        var set = place(new WorkbenchButton("Set", x + w - 136, bodyTop + y, 42, () -> {
            if (ColourEditor.validHex(box.getValue())) {
                change.accept(box.getValue());
            }
        }), y);
        set.active = ColourEditor.validHex(box.getValue());
        box.setResponder(value -> set.active = ColourEditor.validHex(value));
        place(new WorkbenchButton("Inherit", x + w - 88, bodyTop + y, 88, inherit), y);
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
        var input = place(
            new WorkbenchField(font, x, bodyTop + y, Math.max(60, w - 94), 20, Component.literal("Y level")), y);
        input.setValue(Integer.toString(value));
        place(new WorkbenchButton("Set", x + w - 86, bodyTop + y, 86, () -> {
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
    public void inspectionLink(String label, Runnable action) {

        row(label, action);
        inspectionLinks.add(controls.getLast().widget);
    }

    @Override
    public void inspect(boolean active) {

        if (active) {
            inspectionStart = controls.size();
            return;
        }

        for (int i = inspectionStart; i < controls.size(); i++) {
            var widget = controls.get(i).widget;
            if (inspectionLinks.contains(widget) || widget instanceof GroupHeader) {
                continue;
            }

            widget.active = false;
            if (widget instanceof EditBox input) {
                input.setEditable(false);
            }
        }
    }

    @Override
    public void brushLink(String title, BooleanSupplier selected, Runnable action) {

        if (sidePanel) {
            sideTitle = "Brushes";
            var link = button(title, actionX, bodyTop + actionY, actionWidth, action);
            link.selected = selected;
            link.navigation = true;
            link.setTooltip(Tooltip.create(WorkbenchText.label(title)));
            sideControls.add(new Placed(link, actionY));
            actionY += 23;
        }
    }

    @Override
    public void recipeAction(String title, boolean enabled, Runnable action) {

        if (!sidePanel) {
            materialRow(title, enabled, title, action);
            return;
        }

        var b = button(title, actionX, bodyTop + actionY, actionWidth, action);
        b.active = enabled;
        b.setTooltip(Tooltip.create(Component.literal(title)));
        sideControls.add(new Placed(b, actionY));
        actionY += 24;
    }

    @Override
    public void resetRecipeScroll() {

        actionScrollbar.setValue(0);
    }

    @Override
    public void selectableRow(String title, String tooltip, BooleanSupplier selected, Runnable action) {

        var button = place(new WorkbenchButton(title, x, bodyTop + y, w, action), y);
        button.alignLeft = true;
        button.selected = selected;
        button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        y += 27;
    }

    @Override
    public Supplier<String> textInput(String label, String value, int maxLength, String hint, Consumer<String> change) {

        var input = place(new WorkbenchField(font, x, bodyTop + y, w, 20, Component.literal(label)), y);
        input.setMaxLength(maxLength);
        input.setValue(value);
        if (hint != null) {
            input.setHint(Component.literal(hint));
        }

        if (change != null && label.startsWith("Search ")) {
            liveFilter = input;
            input.setResponder(new FilterChange(change));
        }
        else if (change != null) {
            input.setResponder(change);
        }

        y += 27;
        if (input == liveFilter && (label.equals("Search blocks") || label.equals("Search materials"))) {
            recentSearch();
        }

        return input::getValue;
    }

    private void tools() {

        heading("Performance");
        String state = PerformanceDiagnostics.requested() ? "On" : "Off";
        row("Performance diagnostics / " + state, this::togglePerformanceDiagnostics);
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

    private void togglePerformanceDiagnostics() {

        try {
            PerformanceDiagnostics.save(!PerformanceDiagnostics.requested());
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

        int space = w >= 230 ? 100 : 0;
        int sliderWidth = w - 32 - space;
        if (w >= 360) {
            sliderWidth = Math.min(320, w / 2);
        }

        int sliderX = x + w - 32 - sliderWidth - space;
        if (sliderX - x >= font.width(WorkbenchText.label(label)) + 12) {
            labels.add(new Label(label, y + 6, TEXT));
        }
        else {
            labels.add(new Label(label, y, TEXT));
            y += 12;
        }

        EditBox numeric = null;
        if (space > 0) {
            numeric = place(new WorkbenchField(font, x + w - 132, bodyTop + y, 59, 20, WorkbenchText.label(label)), y);
            numeric.setValue(Double.toString(value));
            numeric.setTooltip(Tooltip.create(WorkbenchText.label(label + " (" + min + " to " + max + ")")));
            place(new WorkbenchButton("Set", x + w - 69, bodyTop + y, 33,
                new SetNumber(numeric, min, max, change)), y);
        }

        final EditBox field = numeric;
        var slider = place(
            new WorkbenchSlider(sliderX, bodyTop + y, sliderWidth, 20, Component.empty(),
                (value - min) / (max - min)) {
                {
                    updateMessage();
                }

                private double amount() {

                    return Math.round((min + this.value * (max - min)) * 100) / 100.0;
                }

                protected void updateMessage() {

                    setMessage(WorkbenchText.label(format.apply(amount())));
                }

                protected void applyValue() {

                    change.accept(amount());
                    if (field != null) {
                        field.setValue(Double.toString(amount()));
                        field.setTextColor(TEXT);
                    }

                    if (section == WorkbenchSection.SURFACE && session.surfaceVariant(BiomeIds.canonical(biome))) {
                        refreshOrigins = true;
                    }
                }
            }, y);
        slider.setTooltip(Tooltip.create(WorkbenchText.label(help)));
        var r = place(new WorkbenchButton("R", x + w - 26, bodyTop + y, 26, () -> {
            reset.run();
            rebuildWidgets();
        }), y);
        r.setTooltip(Tooltip.create(WorkbenchText.label("Reset " + label + " to its default")));
        y += 31;
    }

    private final class SetNumber implements Runnable {

        private final EditBox input;
        private final double min;
        private final double max;
        private final DoubleConsumer change;

        SetNumber(EditBox input, double min, double max, DoubleConsumer change) {

            this.input = input;
            this.min = min;
            this.max = max;
            this.change = change;
        }

        @Override
        public void run() {

            try {
                double value = Double.parseDouble(input.getValue().strip());
                if (Double.isFinite(value) && value >= min && value <= max) {
                    change.accept(value);
                    rebuildWidgets();
                    return;
                }
            }
            catch (IllegalArgumentException invalid) {
                // Keep incomplete or invalid input for correction.
            }

            input.setTextColor(0xFFFF8585);
            input.setTooltip(Tooltip.create(WorkbenchText.label("Enter a value from " + min + " to " + max)));
            setFocused(input);
        }
    }

    private final class GroupToggle implements Runnable {

        private final String key;

        GroupToggle(String key) {

            this.key = key;
        }

        @Override
        public void run() {

            if (!collapsed.remove(key)) {
                collapsed.add(key);
            }

            remember();
            rebuildWidgets();
        }
    }

    private static final class GroupHeader extends WorkbenchButton {

        private final String title;
        private final boolean open;

        GroupHeader(String title, int x, int y, int width, boolean open, Runnable action) {

            super(title, x, y, width, action);
            this.title = title;
            this.open = open;
            setHeight(24);
        }

        @Override
        public void extractContents(GuiGraphicsExtractor g, int mx, int my, float dt) {

            if (isHoveredOrFocused()) {
                g.fill(getX(), getY() + 1, getRight(), getBottom() - 1, 0xFF38413E);
            }

            var font = Minecraft.getInstance().font;
            WorkbenchText.heading(g, font, title, getX() + 8, getY() + 7, getWidth() - 32, TEXT);
            SelectorButton.chevron(g, getRight() - 12, getY() + 2, open);
        }
    }

    @Override
    public void origin(String source, String action, Runnable toggle) {

        if (toggle == null) {
            note(source);
            return;
        }

        int size = Math.min(w, font.width(WorkbenchText.label(action)) + 18);
        if (font.width(WorkbenchText.label(source)) + size + 8 <= w) {
            int colour = action.startsWith("Inherit") ? 0xFFEFC084 : 0xFFA5CFF2;
            labels.add(new Label(source, y + 6, colour));
        }
        else {
            note(source);
        }

        var control = place(new WorkbenchButton(action, x + w - size, bodyTop + y, size, toggle), y);
        control.setTooltip(Tooltip.create(WorkbenchText.label(action)));
        y += 24;
    }

    @Override
    public boolean group(String title, String summary) {

        if (y > 0) {
            y += 20;
        }

        String key = section + "/" + title;
        boolean open = !collapsed.contains(key);
        String text = open ? title : title + " / " + summary;
        groups.add(y);
        var header = new GroupHeader(text, x - 7, bodyTop + y, w + 14, open, new GroupToggle(key));
        place(header, y);
        header.setTooltip(Tooltip.create(WorkbenchText.label(text)));
        y += open ? 34 : 18;
        return open;
    }

    private record MixEntry(int index, int current, Consumer<Integer> choose) {

        boolean selected() {

            return index == current;
        }

        void open() {

            if (!selected()) {
                choose.accept(index);
            }
        }
    }

    @Override
    public void mixRow(MixItem item, boolean inherited, Runnable open) {

        String label = (inherited ? "Inspect " : "") + item.label();
        var control = place(new WorkbenchButton(label, x, bodyTop + y, w, open), y);
        control.material(item);
        y += 27;
    }

    @Override
    public void mixInspector(String title, List<MixItem> entries, int selected, Consumer<Integer> choose) {

        var layout = layout(true);
        if (layout.actions() > 0) {
            sidePanel = true;
            sideTitle = title;
            actionWidth = layout.actions();
            w = layout.editor() - 8;
            actionX = x + w + 24;
            for (int i = 0; i < entries.size(); i++) {
                var entry = new MixEntry(i, selected, choose);
                var control = button(entries.get(i).label(), actionX, bodyTop + actionY, actionWidth, entry::open);
                control.selected = entry::selected;
                control.material(entries.get(i));
                sideControls.add(new Placed(control, actionY));
                actionY += 24;
            }
        }
        else if (entries.size() > 1) {
            var previous = new MixEntry(selected - 1, selected, choose);
            var next = new MixEntry(selected + 1, selected, choose);
            int half = (w - 4) / 2;
            place(new WorkbenchButton("Previous", x, bodyTop + y, half, previous::open), y).active = selected > 0;
            place(new WorkbenchButton("Next", x + half + 4, bodyTop + y, half, next::open), y).active =
                selected + 1 < entries.size();
            y += 27;
        }

        heading(entries.get(selected).label());
    }

    @Override
    public void heading(String text) {

        if (y > 0) {
            y += 20;
        }

        groups.add(y);
        labels.add(new Label(text, y, TEXT, true));
        y += 34;
    }

    @Override
    public void note(String text) {

        for (var line : font.split(WorkbenchText.label(text), Math.max(40, w))) {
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

        var button = choiceButton(title, action);
        button.active = enabled;
        if (!tooltip.isEmpty()) {
            button.setTooltip(Tooltip.create(Component.literal(tooltip)));
        }

        y += 27;
    }

    @Override
    public void row(String title, Runnable action) {

        choiceButton(title, action);
        y += 27;
    }

    private WorkbenchButton choiceButton(String title, Runnable action) {

        var id = blockId(title);
        Runnable click = action;
        if (id != null && liveFilter != null) {
            click = new PickMaterial(id, action);
        }

        var control = place(new WorkbenchButton(title, x, bodyTop + y, w, click), y);
        if (id != null) {
            control.blockIcon(id);
            control.setTooltip(Tooltip.create(WorkbenchText.label(title)));
        }

        return control;
    }

    private static Identifier blockId(String title) {

        int colon = title.lastIndexOf(':');
        if (colon < 0) {
            return null;
        }

        int index = Math.max(title.lastIndexOf(' ', colon), title.lastIndexOf('(', colon));
        int end = title.endsWith(")") ? title.length() - 1 : title.length();
        var id = Identifier.tryParse(title.substring(index + 1, end));
        return id != null && BuiltInRegistries.BLOCK.containsKey(id) ? id : null;
    }

    private final class PickMaterial implements Runnable {

        private final Identifier id;
        private final Runnable action;

        PickMaterial(Identifier id, Runnable action) {

            this.id = id;
            this.action = action;
        }

        @Override
        public void run() {

            recentBlocks.remove(id);
            recentBlocks.addFirst(id);
            if (recentBlocks.size() > 6) {
                recentBlocks.removeLast();
            }

            action.run();
        }
    }

    private <T extends AbstractWidget> T place(T widget, int row) {

        controls.add(new Placed(widget, row));
        return addRenderableWidget(widget);
    }

    private WorkbenchButton button(String text, int x, int y, int width, Runnable run) {

        return addRenderableWidget(new WorkbenchButton(text, x, y, width, run));
    }

    private void openDropdown() {

        clearFocus();
        dropdown = new BiomeDropdown(font, biomeButton.getX(), biomeButton.getWidth(), height,
            availableBiomeIds(), biome);
        biomeButton.expanded(true);
    }

    private void closeDropdown() {

        dropdown = null;
        biomeButton.expanded(false);
    }

    private void chooseBiome(String id) {

        closeDropdown();
        if (id.equals(biome)) {
            return;
        }

        remember();
        rememberInspector();
        restoreLocation = true;
        biome = id;
        depositEditor.resetNavigation();
        surfaceEditor.resetNavigation();
        terrainEditor.resetNavigation();
        saveView();
        worldEditor.closePicker();
        regionalEditor.resetNavigation();
        recipeEditor.resetNavigation();
        rebuildWidgets();
    }

    private void positionNav() {

        for (var p : navControls) {
            p.widget.setY(top + 40 + p.row - navScrollbar.value());
            p.widget.visible = p.widget.getY() >= top + 40 && p.widget.getBottom() <= footer - 4;
        }
    }

    private void positionActions() {

        for (var p : sideControls) {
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

        if (dropdown != null) {
            dropdown.scroll(sy);
            return true;
        }

        if (mx >= left && mx < left + nav && my >= top + 40 && my < footer) {
            navScrollbar.scrollBy((int) (-sy * 28));
            positionNav();
            return true;
        }

        if (sidePanel && mx >= actionX && my >= bodyTop && my < bodyBottom) {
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

        if (dropdown != null) {
            if (!dropdown.contains(e.x(), e.y())) {
                closeDropdown();
            }
            else {
                String selected = dropdown.click(e, twice);
                if (selected != null) {
                    chooseBiome(selected);
                }
            }

            return true;
        }

        if (e.button() == 0 && e.y() >= 40 && e.y() < footer) {
            if (e.x() >= nav && e.x() <= nav + 5) {
                divider = 1;
                return true;
            }

            if (sidePanel && Math.abs(e.x() - actionX + 6) <= 3) {
                divider = 2;
                return true;
            }
        }

        if (sidePanel && actionScrollbar.mouseClicked(e)) {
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

        if (dropdown != null) {
            dropdown.drag(e, dx, dy);
            return true;
        }

        if (divider != 0) {
            return true;
        }

        if (sidePanel && actionScrollbar.mouseDragged(e)) {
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

        if (dropdown != null) {
            dropdown.release(e);
            return true;
        }

        if (divider != 0) {
            if (divider == 1) {
                navWidth = Math.max(105, (int) e.x());
            }
            else {
                detailsWidth = Math.max(112, width - (int) e.x() - 22);
            }

            divider = 0;
            remember();
            rebuildWidgets();
            return true;
        }

        boolean handled = (sidePanel && actionScrollbar.mouseReleased(e)) || navScrollbar.mouseReleased(e)
            || scrollbar.mouseReleased(e) || super.mouseReleased(e);
        if (refreshOrigins) {
            rebuildWidgets();
        }

        return handled;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {

        if (dropdown != null) {
            dropdown.search.charTyped(event);
            return true;
        }

        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {

        if (dropdown != null) {
            if (e.key() == 256) {
                closeDropdown();
            }
            else {
                dropdown.search.keyPressed(e);
            }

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
        if (filtering && liveFilter != null) {
            int cursor = liveFilter.getCursorPosition();
            rebuildWidgets();
            if (liveFilter != null) {
                setFocused(liveFilter);
                liveFilter.moveCursorTo(cursor, false);
            }
        }

        session.autosave();
    }

    @Override
    public void onClose() {

        if (!session.readable()) {
            super.onClose();
            return;
        }

        if (hasChanges()) {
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
            if (s.isEmpty()) {
                continue;
            }

            if (!out.isEmpty()) {
                out.append(' ');
            }

            out.append(Character.toUpperCase(s.charAt(0))).append(s.substring(1));
        }

        return out.toString();
    }

    private record SurfaceTab(String id, String activeId, Consumer<String> select) {

        boolean selected() {

            return id.equals(activeId);
        }

        void activate() {

            if (!selected()) {
                select.accept(id);
            }
        }
    }

    @Override
    public void surfaceTargets(List<RegionVariant> variants, String current, boolean regional,
                               Consumer<String> select) {

        String activeId = regional ? current : "";
        int baseWidth = tabWidth("Biome base");
        int required = baseWidth;
        for (var variant : variants) {
            required += 4 + tabWidth(variant.name());
        }

        int start = x - 8;
        int available = w + 16;
        boolean compact = required > available;
        boolean more = compact && variants.size() > 1;
        int moreWidth = more ? tabWidth("More...") + 4 : 0;
        baseWidth = Math.min(baseWidth, (available - moreWidth - 4) / 2);
        surfaceTab("Biome base", start, baseWidth, new SurfaceTab("", activeId, select));
        start += baseWidth + 4;
        for (var variant : variants) {
            if (compact && !current.equals(variant.id())) {
                continue;
            }

            int size = tabWidth(variant.name());
            if (compact) {
                size = available - baseWidth - 4 - moreWidth;
            }

            surfaceTab(variant.name(), start, size, new SurfaceTab(variant.id(), activeId, select));
            start += size + 4;
        }

        if (more) {
            button("More...", start, bodyTop, moreWidth - 4, this::openRegions)
                .setTooltip(Tooltip.create(WorkbenchText.label("Choose another regional variant")));
        }

        bodyTop += 28;
    }

    private void openRegions() {

        go(WorkbenchSection.REGIONS);
    }

    private int tabWidth(String label) {

        return font.width(WorkbenchText.label(label)) + 20;
    }

    private void surfaceTab(String label, int start, int size, SurfaceTab tab) {

        var control = button(label, start, bodyTop, size, tab::activate);
        control.selected = tab::selected;
        String help = "Edit " + label + " only. The biome base stays unchanged.";
        if (tab.id().isEmpty()) {
            help = "Changes also affect variants that inherit these settings.";
        }

        control.setTooltip(Tooltip.create(WorkbenchText.label(help)));
    }

    private String sectionHeading() {

        if (reviewing) {
            return "Review changes";
        }

        String scope;
        if (section == WorkbenchSection.WORLD || section == WorkbenchSection.TERRAIN
            || section == WorkbenchSection.MOUNTAINS || section == WorkbenchSection.GLOBAL_COLOURS
            || section == WorkbenchSection.SIMPLEX || section == WorkbenchSection.BIOME_MAP) {
            scope = "Global";
        }
        else if (section == WorkbenchSection.TOOLS || section == WorkbenchSection.WAYPOINTS) {
            scope = "Session";
        }
        else {
            scope = name(biome);
        }

        if (section == WorkbenchSection.SURFACE) {
            String key = BiomeIds.canonical(biome);
            String target = session.surfaceVariant(key) ? session.selectedVariant(key).name() : "Biome base";
            return scope + " / Surface / " + target;
        }

        if (section == WorkbenchSection.DECORATIONS) {
            String key = BiomeIds.canonical(biome);
            String target = session.surfaceVariant(key) ? session.selectedVariant(key).name() : "Biome base";
            return scope + " / Decorations / " + target;
        }

        return scope + " / " + section.label;
    }

    private boolean hasChanges() {

        var baseline = GenerationSettingsStore.baseline(session.seed());
        if (comparedDraft != session.draft() || comparedBaseline != baseline || comparedApplied != session.applied()) {
            comparedDraft = session.draft();
            comparedApplied = session.applied();
            reloadRequired = comparedDraft != null && !comparedDraft.equals(comparedApplied);
            comparedBaseline = baseline;
            dirty = GenerationSettingsStore.changed(session.seed(), comparedDraft);
        }

        return dirty;
    }

    private void toggleReview() {

        remember();
        rememberInspector();
        reviewing = !reviewing;
        discardConfirm = false;
        rebuildWidgets();
    }

    private void buildReview() {

        if (!hasChanges()) {
            heading("No unapplied changes");
            note(statusText());
            return;
        }

        var changes = WorkbenchChanges.between(comparedBaseline, comparedDraft);
        heading(changes.size() == 1 ? "1 changed section" : changes.size() + " changed sections");
        note("Choose a section to inspect it. Apply saves all changes together.");
        note("Apply & Reload regenerates the Overworld. Immediately saved preferences are separate.");
        String previous = null;
        for (var change : changes) {
            String scope = change.biome().isEmpty() ? "Global" : name(change.biome());
            if (change.section() == WorkbenchSection.SURFACE || change.section() == WorkbenchSection.DECORATIONS) {
                scope += " / " + reviewTarget(change);
            }

            if (!scope.equals(previous)) {
                heading(scope);
                previous = scope;
            }

            row(change.section().label, new VisitChange(change));
        }

        heading("Discard changes");
        if (discardConfirm) {
            note("All unapplied changes will be lost and Workbench will close.");
            row("Keep editing", this::confirmDiscard);
            row("Discard all and close", this::discardAndClose);
        }
        else {
            row("Discard all changes...", this::confirmDiscard);
        }
    }

    private String reviewTarget(WorkbenchChanges change) {

        if (change.variant().isEmpty()) {
            return "Biome base";
        }

        String key = BiomeIds.canonical(change.biome());
        for (var variant : session.draft().regions().variants(key)) {
            if (variant.id().equals(change.variant())) {
                return variant.name();
            }
        }

        return change.variant() + " (removed)";
    }

    private void confirmDiscard() {

        discardConfirm = !discardConfirm;
        rebuildWidgets();
    }

    private final class VisitChange implements Runnable {

        private final WorkbenchChanges change;

        VisitChange(WorkbenchChanges change) {

            this.change = change;
        }

        @Override
        public void run() {

            if (!change.biome().isEmpty()) {
                biome = change.biome();
                String key = BiomeIds.canonical(biome);
                if (!change.variant().isEmpty()) {
                    for (var variant : session.draft().regions().variants(key)) {
                        if (variant.id().equals(change.variant())) {
                            session.chooseVariant(key, change.variant());
                            go(change.section());
                            return;
                        }
                    }

                    go(WorkbenchSection.REGIONS);
                    return;
                }

                if (change.section() == WorkbenchSection.SURFACE || change.section() == WorkbenchSection.DECORATIONS) {
                    session.surfaceVariant(key, false);
                }
            }

            go(change.section());
        }
    }

    private String statusText() {

        if (!session.error().isEmpty()) {
            return session.error();
        }

        String status;
        if (hasChanges()) {
            status = "Unapplied edits";
        }
        else if (!reloadRequired) {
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
        g.fill(left + nav, top + 37, left + nav + 1, footer, LINE);
        g.fill(left, top + 36, pw, top + 37, LINE);
        g.fill(left + 1, footer, left + pw - 1, top + ph - 1, NAV);
        g.fill(left, footer, left + pw, footer + 1, LINE);
        g.enableScissor(left, top + 40, left + nav, footer - 4);
        for (var n : navHeadings) {
            int start = top + 40 + n.y - navScrollbar.value();
            g.fill(left + 6, start, left + nav - 11, start + 23, HEADER);
            g.fill(left + 6, start + 22, left + nav - 11, start + 23, LINE);
            WorkbenchText.heading(g, font, n.text, left + 12, start + 6, nav - 29, TEXT);
        }

        g.disableScissor();
        if (!navControls.isEmpty() && navControls.getLast().row + 20 > footer - top - 44) {
            navScrollbar.render(g, mx, my);
        }

        WorkbenchText.heading(g, font, "RTG Workbench", 10, 13, biomeButton.getX() - 20, ACCENT);
        WorkbenchText.heading(g, font, sectionHeading(), x, 44, w, TEXT);
        g.enableScissor(x - 8, bodyTop, x + w + 8, bodyBottom);
        for (int i = 0; i < groups.size(); i++) {
            int start = bodyTop + groups.get(i) - scrollbar.value();
            int end = bodyTop + y + 6 - scrollbar.value();
            if (i + 1 < groups.size()) {
                end = bodyTop + groups.get(i + 1) - 14 - scrollbar.value();
            }

            if (end > bodyTop && start < bodyBottom) {
                g.fill(x - 8, start, x + w + 8, end, PANEL);
                g.fill(x - 8, start, x + w + 8, start + 24, HEADER);
                g.outline(x - 8, start, w + 16, end - start, LINE);
            }
        }

        for (var l : labels) {
            int rowY = bodyTop + l.row - scrollbar.value();
            if (rowY + 24 <= bodyTop || rowY >= bodyBottom) {
                continue;
            }

            if (l.heading) {
                WorkbenchText.heading(g, font, l.text, x + 1, rowY + 7, w - 2, TEXT);
            }
            else {
                g.text(font, WorkbenchText.fit(font, WorkbenchText.label(l.text), w), x, rowY, l.colour, false);
            }
        }

        for (var swatch : swatches) {
            g.fill(x + w - 18, bodyTop + swatch.row - scrollbar.value(), x + w - 2,
                bodyTop + swatch.row + 10 - scrollbar.value(), 0xFF000000 | swatch.colour);
        }

        g.disableScissor();
        scrollbar.render(g, mx, my);
        if (sidePanel) {
            g.fill(actionX - 6, top + 40, actionX - 5, bodyBottom, LINE);
            WorkbenchText.heading(g, font, sideTitle, actionX, 44, actionWidth, ACCENT);
            actionScrollbar.render(g, mx, my);
        }

        if (divider == 0 && my >= 40 && my < footer) {
            if (mx >= nav && mx <= nav + 5) {
                g.fill(nav, 40, nav + 2, footer, ACCENT);
            }

            if (sidePanel && Math.abs(mx - actionX + 6) <= 3) {
                g.fill(actionX - 6, 40, actionX - 4, footer, ACCENT);
            }
        }

        String status = statusText();
        g.text(font, WorkbenchText.fit(font, WorkbenchText.label(status), pw - 89), left + 10, footer + 6,
            session.error().isEmpty() ? MUTED : 0xFFFF8585, false);
        reload.active = session.readable() && !WorldRegeneration.busy();
        apply.active = reload.active && hasChanges();
        if (dropdown == null) {
            super.extractRenderState(g, mx, my, dt);
            if (divider != 0) {
                g.fill(mx, 40, mx + 2, footer, ACCENT);
            }
        }
        else {
            super.extractRenderState(g, -1, -1, dt);
            dropdown.draw(g, font, mx, my, dt);
        }
    }

    private boolean saveSettings() {

        if (!save()) {
            return false;
        }

        try {
            GenerationSettingsStore.apply(session.seed(), session.draft());
            if (reviewing) {
                discardConfirm = false;
                rebuildWidgets();
            }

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
