package com.whichonespink.rtg.config.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminScrollbar;
import com.whichonespink.rtg.client.gui.AdminTheme;
import com.whichonespink.rtg.config.ColourSettings;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;

import static com.whichonespink.rtg.config.ui.ColourBiomeCatalogue.biomeName;
import static com.whichonespink.rtg.config.ui.ColourBiomeCatalogue.modName;

/**
 * Browses and edits global, mod and biome colour overrides within one configuration session.
 *
 * <p>The selected scope identifies the JSON object edited by ColourSettingRow. An empty scope shows the
 * biome browser instead. Navigation, scroll positions and unfinished grass inputs belong to this screen,
 * while the session owns the draft and its validation.
 *
 * <p>Saving and discarding use ConfigScreen's shared workflow. ColourPreview can temporarily apply the
 * decoded colour draft in the current world without saving it.
 */
public final class ColourConfigScreen extends AdminScreen implements ConfigPanel {

    private static final List<String> GRASS = List.of("enabled", "colour", "strength", "scale", "balance",
        "softness", "irregularity", "pattern_seed");
    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private int left;
    private int bodyWidth;
    private final ConfigScreen parent;
    private final ConfigEditingSession session;
    private final ColourBiomeCatalogue catalogue;
    private final Map<String, String> inputs = new HashMap<>();
    private final Map<String, Integer> positions = new HashMap<>();
    private final List<ColourSettingRow> rows = new ArrayList<>();
    private List<String> scope = List.of("global");
    private String view = "global";
    private int contentTop;
    private int rowHeight;
    private int toolbar;
    private final List<Target> browserRows = new ArrayList<>();
    private String mod = "";
    private String query = "";
    private boolean advanced;
    private int offset;
    private int capacity;
    private int count;
    private String error = "";
    private boolean saved;
    private EditBox search;
    private Button save;
    private Button preview;

    public ColourConfigScreen(ConfigScreen parent, ConfigEditingSession session) {

        super(label("title"));
        this.parent = parent;
        this.session = session;
        catalogue = new ColourBiomeCatalogue(Minecraft.getInstance(), session.colours());
    }

    public void showInvalid() {

        var warnings = session.colourWarnings();
        if (warnings.isEmpty()) {
            return;
        }

        String warning = warnings.getFirst();
        JsonObject root = session.colours();
        scope = List.of("global");
        for (String section : List.of("namespaces", "biomes")) {
            if (!root.has(section) || !root.get(section).isJsonObject()) {
                continue;
            }

            for (String id : root.getAsJsonObject(section).keySet()) {
                if (warning.startsWith("biome-colours." + section + "." + id + ".")) {
                    scope = List.of(section, id);
                }
            }
        }

        if (scope.size() > 1) {
            mod = scope.getLast();
            if (scope.getFirst().equals("biomes")) {
                mod = mod.substring(0, mod.indexOf(':'));
            }
        }

        view = scope.getFirst();
        advanced = true;
        query = "";
        int index = 0;
        if (warning.contains(".grass_variation.")) {
            index = BiomeColourSettings.Field.values().length;
            for (String key : GRASS) {
                if (warning.contains(".grass_variation." + key + ":")) {
                    break;
                }

                index++;
            }
        }
        else {
            for (var field : BiomeColourSettings.Field.values()) {
                if (warning.contains("." + field.key() + ":")) {
                    break;
                }

                index++;
            }
        }

        positions.put(location(), index);
        if (minecraft != null) {
            rebuildWidgets();
        }
    }

    private String location() {

        return view + ":" + scope + ":" + mod + ":" + query + ":" + advanced;
    }

    @Override
    public int modalTop() {

        return toolbar;
    }

    @Override
    protected void init() {

        rows.clear();
        browserRows.clear();
        left = 24;
        bodyWidth = width - 48;
        var secondary = List.of(
            new ConfigNavigation.Item("global", label("global"), this::global),
            new ConfigNavigation.Item("namespaces", label("mod_defaults"), this::mods),
            new ConfigNavigation.Item("biomes", label("biome_overrides"), this::browse));
        toolbar = ConfigNavigation.build(width, height, parent.navigation(), "colours", secondary, view,
            this::addRenderableWidget);
        int half = (bodyWidth - 8) / 2;
        if (view.equals("biomes") && scope.isEmpty()) {
            search = addRenderableWidget(new EditBox(font, left, toolbar + 20, half, 20, label("find_biome")));
            search.setHint(label("find_biome"));
            search.setValue(query);
            search.setResponder(this::searchChanged);
            Component modTitle = Component.translatable("rtg.config.all_mods");
            if (!mod.isEmpty()) {
                modTitle = Component.literal(modName(mod));
            }

            selectButton(modTitle, this::chooseMod, left + half + 8, toolbar + 20, half);
        }
        else {
            if (view.equals("namespaces")) {
                selectButton(Component.literal(modName(mod)), this::chooseMod, left, toolbar + 20, half);
            }
            else if (view.equals("biomes")) {
                selectButton(Component.literal(biomeName(scope.getLast())), this::chooseBiome,
                    left, toolbar + 20, half);
            }

            button(label(advanced ? "basic" : "advanced"), this::advanced, left + half + 8,
                toolbar + 20, (half - 4) / 2);
            button(label("reset_scope"), this::reset, left + half + 12 + (half - 4) / 2,
                toolbar + 20, (half - 4) / 2);
        }

        contentTop = toolbar + 56;
        rowHeight = scope.isEmpty() ? 56 : 76;
        if (height < 360) {
            contentTop = toolbar + 52;
            rowHeight = scope.isEmpty() ? 48 : 64;
        }
        capacity = Math.max(1, (height - contentTop - 72) / rowHeight);
        offset = positions.getOrDefault(location(), 0);
        count = 0;
        if (scope.isEmpty()) {
            buildBrowser();
        }
        else {
            buildFields();
        }

        scrollbar.configure(width - 10, contentTop, Math.max(12, height - contentTop - 72), capacity, count);
        scrollbar.setValue(offset);
        int third = (bodyWidth - 8) / 3;
        save = button(Component.translatable("rtg.config.review"), this::save, left, height - 28, third);
        button(Component.translatable("rtg.config.discard"), parent::discardAll,
            left + third + 4, height - 28, third);
        button(Component.translatable("rtg.config.done"), this::finish,
            left + 2 * (third + 4), height - 28, third);
        preview = button(label("preview"), this::preview, width - 174, height - 62, 150);
        validate();
    }

    private void buildBrowser() {

        var matching = catalogue.matching(mod, query);

        count = matching.size();
        offset = Math.min(offset, Math.max(0, count - capacity));
        for (int index = offset; index < Math.min(count, offset + capacity); index++) {
            var target = new Target(matching.get(index));
            target.y = contentTop + (index - offset) * rowHeight;
            browserRows.add(target);
            button(label("edit"), target::open, left + bodyWidth - 108, target.y + 7, 108);
        }
    }

    private void selectButton(Component text, Button.OnPress action, int x, int y, int size) {

        addRenderableWidget(new AdminButton(text, action, x, y, size, 20, AdminButton.Kind.SELECT))
            .setTooltip(Tooltip.create(text));
    }

    private void chooseMod(Button button) {

        var choices = new ArrayList<ConfigChoiceScreen.Choice>();
        if (view.equals("biomes")) {
            choices.add(new ConfigChoiceScreen.Choice("", Component.translatable("rtg.config.all_mods"),
                Component.empty()));
        }

        for (String id : catalogue.mods()) {
            choices.add(new ConfigChoiceScreen.Choice(id, Component.literal(modName(id)), Component.literal(id)));
        }

        minecraft.setScreenAndShow(new ConfigChoiceScreen(this, label("mod_defaults"), choices, mod,
            this::selectMod, button));
    }

    private void selectMod(String id) {

        mod = id;
        if (view.equals("namespaces")) {
            scope = List.of("namespaces", id);
        }
        else {
            scope = List.of();
        }

        rebuildWidgets();
    }

    private void chooseBiome(Button button) {

        var choices = new ArrayList<ConfigChoiceScreen.Choice>();
        for (String id : catalogue.biomes()) {
            choices.add(new ConfigChoiceScreen.Choice(id, Component.literal(biomeName(id)), Component.literal(id)));
        }

        minecraft.setScreenAndShow(new ConfigChoiceScreen(this, label("biome_overrides"), choices,
            scope.getLast(), this::selectBiome, button));
    }

    private void selectBiome(String id) {

        new Target(id).open(null);
    }

    private void browse(Button button) {

        view = "biomes";
        scope = List.of();
        rebuildWidgets();
    }

    private List<String> editingScope() {

        return scope;
    }

    private boolean advancedSettings() {

        return advanced;
    }

    private void buildFields() {

        var fields = new ArrayList<String>();
        for (var field : BiomeColourSettings.Field.values()) {
            fields.add(field.key());
        }

        if (advanced) {
            for (String key : GRASS) {
                fields.add("grass_variation." + key);
            }
        }

        count = fields.size();
        offset = Math.min(offset, Math.max(0, count - capacity));
        for (int index = offset; index < Math.min(count, offset + capacity); index++) {
            var row = new ColourSettingRow(this, session, this::editingScope, inputs, catalogue.biomes(),
                this::advancedSettings,
                fields.get(index), contentTop + (index - offset) * rowHeight, left, bodyWidth);
            rows.add(row);
            row.create(this::addRenderableWidget, this::validate, this::rebuildWidgets);
        }
    }

    private ColourOverrides decoded() {

        return ColourSettings.decode(session.colours(), "biome-colours", new ArrayList<>());
    }

    private void validate() {

        var warnings = session.colourWarnings();
        error = warnings.isEmpty() ? "" : warnings.getFirst();
        boolean valid = warnings.isEmpty();
        save.active = valid && session.firstInvalid() == null && session.isDirty();
        if (!valid) {
            save.setTooltip(Tooltip.create(Component.literal(String.join("\n", warnings))));
        }

        preview.active = valid && BiomeColourClient.canPreviewConfig();
        preview.setTooltip(Tooltip.create(label("preview_help")));
    }

    void global(Button button) {

        view = "global";
        scope = List.of("global");
        query = "";
        rebuildWidgets();
    }

    void mods(Button button) {

        view = "namespaces";
        if (mod.isEmpty()) {
            mod = catalogue.mods().contains("minecraft") ? "minecraft" : catalogue.mods().getFirst();
        }

        scope = List.of("namespaces", mod);
        rebuildWidgets();
    }

    private void searchChanged(String text) {

        int cursor = search.getCursorPosition();
        query = text;
        rebuildWidgets();
        search.setCursorPosition(Math.min(cursor, query.length()));
        setFocused(search);
    }

    private void advanced(Button button) {

        advanced = !advanced;
        rebuildWidgets();
    }

    private void scroll(int direction) {

        positions.put(location(), Math.clamp(offset + direction, 0, Math.max(0, count - capacity)));
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if ((event.key() == GLFW.GLFW_KEY_PAGE_UP || event.key() == GLFW.GLFW_KEY_PAGE_DOWN)) {
            scroll(event.key() == GLFW.GLFW_KEY_PAGE_UP ? -capacity : capacity);
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (y >= contentTop && y < height - 75 && vertical != 0) {
            scroll(vertical > 0 ? -1 : 1);
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (scrollbar.mouseClicked(event)) {
            positions.put(location(), scrollbar.value());
            rebuildWidgets();
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (scrollbar.mouseDragged(event)) {
            positions.put(location(), scrollbar.value());
            rebuildWidgets();
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        boolean handled = scrollbar.mouseReleased(event);
        return super.mouseReleased(event) || handled;
    }

    private void save(Button button) {

        parent.review(this);
    }

    private void preview(Button button) {

        ColourPreview.start(this, decoded());
    }

    private void finish(Button button) {

        minecraft.setScreenAndShow(parent);
        parent.onClose();
    }

    private void reset(Button button) {

        minecraft.setScreenAndShow(new Reset());
    }

    private void confirmReset(boolean confirmed) {

        if (confirmed) {
            for (var field : BiomeColourSettings.Field.values()) {
                session.setColour(scope, field.key(), "INHERIT");
            }

            for (String field : GRASS) {
                session.setGrass(scope, field, null);
            }

            inputs.clear();
        }

        minecraft.setScreenAndShow(this);
    }

    void saved() {

        inputs.clear();
        saved = true;
    }

    @Override
    public void onClose() {

        finish(null);
    }

    @Override
    public boolean isPauseScreen() {

        return true;
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {

        for (Target target : browserRows) {
            card(graphics, left - 8, target.y - 8, bodyWidth + 16, rowHeight - 8);
        }

        for (ColourSettingRow row : rows) {
            row.renderPanel(graphics, rowHeight);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        super.extractRenderState(graphics, x, y, delta);
        graphics.text(font, Component.translatable("rtg.config.title"), 16, 11, AdminTheme.ALMOND, false);
        scrollbar.render(graphics, x, y);
        Component heading = label("biome_overrides");
        if (view.equals("global")) {
            heading = label("global");
        }
        else if (view.equals("namespaces")) {
            heading = label("mod_defaults");
        }
        else if (!scope.isEmpty()) {
            heading = Component.literal(biomeName(scope.getLast()));
        }

        graphics.text(font, heading, left, toolbar + 2, AdminTheme.ALMOND, false);
        for (Target target : browserRows) {
            graphics.text(font, font.plainSubstrByWidth(biomeName(target.id), bodyWidth - 120),
                left, target.y + 4, AdminTheme.PANEL_TEXT, false);
            graphics.text(font, font.plainSubstrByWidth(modName(target.id.substring(0, target.id.indexOf(':')))
                + " / " + target.id, bodyWidth - 120), left, target.y + 19, AdminTheme.PANEL_TEXT, false);
        }

        if (scope.isEmpty() && count == 0) {
            graphics.text(font, Component.translatable("rtg.config.empty"), left, contentTop, AdminTheme.ALMOND, false);
        }

        for (ColourSettingRow row : rows) {
            row.render(graphics, x, y);
        }

        Component note = label("draft_help");
        if (saved && !session.isDirty()) {
            note = label("saved");
        }
        else if (minecraft.getConnection() == null) {
            note = label("limited_inventory");
        }

        int colour = AdminTheme.ALMOND;
        if (!error.isEmpty()) {
            note = Component.literal(error);
            colour = 0xffff7777;
        }

        if (height >= 360) {
            graphics.text(font, font.plainSubstrByWidth(note.getString(), bodyWidth - 170), left,
                height - 56, colour, false);
        }

        save.setTooltip(Tooltip.create(note));
    }

    private Button button(Component label, Button.OnPress action, int x, int y, int size) {

        AdminButton.Kind kind = AdminButton.Kind.ACTION;
        if (label.equals(Component.translatable("rtg.config.review"))) {
            kind = AdminButton.Kind.PRIMARY;
        }

        return addRenderableWidget(new AdminButton(label, action, x, y, size, 20, kind));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config.colour." + key);
    }

    private final class Target {

        private final String id;
        private int y;

        private Target(String id) {

            this.id = id;
        }

        private void open(Button button) {

            view = "biomes";
            mod = id.substring(0, id.indexOf(':'));
            scope = List.of("biomes", id);

            query = "";
            rebuildWidgets();
        }
    }

    private final class Reset extends ConfigConfirmScreen {

        private Reset() {

            super(ColourConfigScreen.this, ColourConfigScreen.this::confirmReset, label("reset_scope"), label("reset_help"));
        }
    }
}
