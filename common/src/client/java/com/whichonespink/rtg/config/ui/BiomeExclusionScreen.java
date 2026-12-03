package com.whichonespink.rtg.config.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminScrollbar;
import com.whichonespink.rtg.client.gui.AdminTheme;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Edits biome exclusions and the fallback biome in the shared configuration draft.
 *
 * <p>The inventory combines registered biomes with saved exclusions so missing mod biomes remain visible.
 * Without a connection, placement definitions supply the available inventory. Fallback choices must also
 * belong to the placement definitions and exclude underground variants. The selected fallback can't be
 * disabled here.
 *
 * <p>Generation editability comes from the session. Review, save and discard return to ConfigScreen's
 * shared workflow rather than writing a separate file.
 */
public final class BiomeExclusionScreen extends AdminScreen implements ConfigPanel {

    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private int contentTop;
    private int toolbar;
    private int left;
    private int bodyWidth;
    private final ConfigScreen parent;
    private final ConfigEditingSession session;
    private final List<Entry> entries = new ArrayList<>();
    private final List<String> namespaces = new ArrayList<>();
    private final List<Visible> visible = new ArrayList<>();
    private List<Entry> matches = List.of();
    private String query = "";
    private String namespace = "";
    private String error = "";
    private boolean excludedOnly;
    private boolean fallbackPage;
    private boolean registryAvailable;
    private int offset;
    private int capacity;
    private EditBox search;

    public BiomeExclusionScreen(ConfigScreen parent, ConfigEditingSession session) {

        super(label("biomes"));
        this.parent = parent;
        this.session = session;
        inventory();
    }

    private void inventory() {

        Minecraft client = Minecraft.getInstance();
        PlacementDefinitions definitions = PlacementDefinitions.baseline();
        var server = client.getSingleplayerServer();
        if (server != null && server.overworld().getChunkSource().getGenerator().getBiomeSource()
            instanceof RtgBiomeSource source) {
            definitions = source.placementDefinitions();
        }

        var registered = new TreeSet<String>();
        if (client.getConnection() != null) {
            registryAvailable = true;
            for (var holder : client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
                .listElements().toList()) {
                registered.add(holder.key().identifier().toString());
            }
        }
        else {
            registered.addAll(definitions.biomeIds());
        }

        var all = new TreeSet<>(registered);
        for (String id : session.excluded()) {
            all.add(canonical(id));
        }

        all.add(session.fallback());
        Set<String> caves = definitions.definition("biome_relationships", BiomeRelationships.class)
            .group("underground_variants");
        var mods = new TreeSet<String>();
        var eligibleFallbacks = new TreeSet<String>();
        for (String id : all) {
            if (id.isBlank()) {
                continue;
            }

            id = canonical(id);
            String mod = id.substring(0, id.indexOf(':'));
            mods.add(mod);
            boolean cave = caves.contains(id) || caves.contains(id.replace("minecraft:", ""))
                || Set.of("minecraft:deep_dark", "minecraft:lush_caves", "minecraft:dripstone_caves",
                "minecraft:sulfur_caves").contains(id);
            boolean eligible = registered.contains(id) && definitions.biomeIds().contains(id) && !cave;
            if (eligible) {
                eligibleFallbacks.add(id);
            }

            String name = Component.translatableWithFallback("biome." + id.replace(':', '.'), friendly(id)).getString();
            entries.add(new Entry(id, name, mod, eligible, registered.contains(id)));
        }

        session.fallbackCandidates(eligibleFallbacks);
        entries.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        namespaces.add("");
        namespaces.addAll(mods);
    }

    @Override
    public int modalTop() {

        return toolbar;
    }

    @Override
    protected void init() {

        visible.clear();
        left = 24;
        bodyWidth = width - 48;
        toolbar = ConfigNavigation.build(width, height, parent.navigation(), "generation",
            parent.generationNavigation(), "exclusions", this::addRenderableWidget);
        var pages = List.of(
            new ConfigNavigation.Item("exclusions", label("biomes"), this::showExclusions),
            new ConfigNavigation.Item("fallback", label("fallback"), this::showFallback));
        toolbar = ConfigNavigation.tabs(width, toolbar, pages, fallbackPage ? "fallback" : "exclusions",
            2, height < 360 ? 20 : 24, this::addRenderableWidget) + 12;
        int third = (bodyWidth - 8) / 3;
        contentTop = toolbar + 36;
        if (fallbackPage) {
            selectButton(Component.literal(label("fallback").getString() + ": " + friendly(session.fallback())),
                this::toggleFallback, left, toolbar, bodyWidth).active = session.generationEditable();
            scrollbar.configure(width - 10, contentTop, 12, 1, 0);
        }
        else {
            search = addRenderableWidget(new EditBox(font, left, toolbar, third, 20,
                label("colour.find_biome")));
            search.setValue(query);
            search.setResponder(this::searchChanged);
            search.setHint(label("colour.find_biome"));
            selectButton(modLabel(), this::nextMod, left + third + 4, toolbar, third);
            selectButton(label(excludedOnly ? "excluded_only" : "all_biomes"), this::toggleExcluded,
                left + 2 * (third + 4), toolbar, third);
            matches = matching();
            capacity = Math.max(1, (height - contentTop - 60) / 44);
            offset = Math.clamp(offset, 0, Math.max(0, matches.size() - capacity));
            for (int index = offset; index < Math.min(matches.size(), offset + capacity); index++) {
                var row = new Visible(matches.get(index), contentTop + (index - offset) * 44);
                visible.add(row);
                row.create();
            }

            scrollbar.configure(width - 10, contentTop, Math.max(12, height - contentTop - 60), capacity,
                matches.size());
            scrollbar.setValue(offset);
        }

        button(label("review"), this::save, left, height - 28, third).active = session.isDirty()
            && session.firstInvalid() == null && session.colourWarnings().isEmpty();
        button(label("discard"), parent::discardAll, left + third + 4, height - 28, third);
        button(label("done"), this::done, left + 2 * (third + 4), height - 28, third);
    }

    private void showExclusions(Button button) {

        fallbackPage = false;
        rebuildWidgets();
    }

    private void showFallback(Button button) {

        fallbackPage = true;
        rebuildWidgets();
    }

    public void search(String text) {

        fallbackPage = false;
        query = text;
        namespace = "";
        excludedOnly = false;
        offset = 0;
    }

    private Component modLabel() {

        if (namespace.isEmpty()) {
            return label("all_mods");
        }

        if (namespace.equals("minecraft")) {
            return Component.literal("Minecraft");
        }

        var mod = RtgPlatform.getModInfo(namespace);
        if (mod.isPresent()) {
            return Component.literal(mod.get().name());
        }

        return Component.literal(namespace);
    }

    private void thumbChanged() {

        if (offset != scrollbar.value()) {
            offset = scrollbar.value();
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (scrollbar.mouseClicked(event)) {
            thumbChanged();
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (scrollbar.mouseDragged(event)) {
            thumbChanged();
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        boolean handled = scrollbar.mouseReleased(event);
        return super.mouseReleased(event) || handled;
    }

    private List<Entry> matching() {

        var result = new ArrayList<Entry>();
        String needle = query.toLowerCase(Locale.ROOT);
        for (Entry entry : entries) {
            if ((!namespace.isEmpty() && !namespace.equals(entry.namespace()))
                || (excludedOnly && session.allowed(entry.id()))) {
                continue;
            }

            if ((entry.name() + " " + entry.id()).toLowerCase(Locale.ROOT).contains(needle)) {
                result.add(entry);
            }
        }

        return result;
    }

    private void searchChanged(String text) {

        int cursor = search.getCursorPosition();
        query = text;
        offset = 0;
        rebuildWidgets();
        search.setCursorPosition(Math.min(cursor, query.length()));
        setFocused(search);
    }

    private void nextMod(Button button) {

        var choices = new ArrayList<ConfigChoiceScreen.Choice>();
        for (String id : namespaces) {
            Component name = Component.literal(id);
            if (id.isEmpty()) {
                name = label("all_mods");
            }
            else if (id.equals("minecraft")) {
                name = Component.literal("Minecraft");
            }
            else {
                var container = RtgPlatform.getModInfo(id);
                if (container.isPresent()) {
                    name = Component.literal(container.get().name());
                }
            }

            choices.add(new ConfigChoiceScreen.Choice(id, name, Component.literal(id)));
        }

        minecraft.setScreenAndShow(new ConfigChoiceScreen(this, label("all_mods"), choices,
            namespace, this::chooseMod, button));
    }

    private void chooseMod(String id) {

        namespace = id;
        offset = 0;
        rebuildWidgets();
    }

    private void toggleExcluded(Button button) {

        var choices = List.of(
            new ConfigChoiceScreen.Choice("all", label("all_biomes"), label("admin.all_biomes_help")),
            new ConfigChoiceScreen.Choice("excluded", label("excluded_only"), label("admin.excluded_help")));
        minecraft.setScreenAndShow(new ConfigChoiceScreen(this, label("biomes"), choices,
            excludedOnly ? "excluded" : "all", this::chooseFilter, button));
    }

    private void chooseFilter(String choice) {

        excludedOnly = choice.equals("excluded");
        offset = 0;
        rebuildWidgets();
    }

    private void toggleFallback(Button button) {

        var choices = new ArrayList<ConfigChoiceScreen.Choice>();
        for (Entry entry : entries) {
            if (entry.fallbackEligible()) {
                choices.add(new ConfigChoiceScreen.Choice(entry.id(), Component.literal(entry.name()),
                    Component.literal(entry.id())));
            }
        }

        minecraft.setScreenAndShow(new ConfigChoiceScreen(this, label("fallback"), choices,
            session.fallback(), this::chooseFallback, button));
    }

    private void chooseFallback(String id) {

        try {
            session.setFallback(id);
            error = "";
        }
        catch (IllegalArgumentException | IllegalStateException exception) {
            error = exception.getMessage();
        }

        rebuildWidgets();
    }

    private void stay(Button button) {

        rebuildWidgets();
    }

    private void save(Button button) {

        parent.review(this);
    }

    private Button selectButton(Component text, Button.OnPress action, int x, int y, int size) {

        var button = addRenderableWidget(new AdminButton(text, action, x, y, size, 20, AdminButton.Kind.SELECT));
        button.setTooltip(Tooltip.create(text));
        return button;
    }

    private void scroll(int amount) {

        if (fallbackPage) {
            return;
        }

        offset = Math.clamp(offset + amount, 0, Math.max(0, matches.size() - capacity));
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

        if (y >= contentTop && y < height - 50 && vertical != 0) {
            scroll(vertical > 0 ? -1 : 1);
            return true;
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    private void done(Button button) {

        minecraft.setScreenAndShow(parent);
        parent.onClose();
    }

    @Override
    public void onClose() {

        done(null);
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {

        for (Visible row : visible) {
            card(graphics, left - 8, row.y - 8, bodyWidth + 16, 36);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        super.extractRenderState(graphics, x, y, delta);
        graphics.text(font, label("title"), 16, 11, AdminTheme.ALMOND, false);
        scrollbar.render(graphics, x, y);
        if (!fallbackPage && matches.isEmpty()) {
            graphics.text(font, label("empty"), left, contentTop, AdminTheme.ALMOND, false);
        }

        for (Visible row : visible) {
            row.render(graphics);
        }

        Component note = label("biome_scope");
        if (!registryAvailable) {
            note = label("biome_inventory");
        }

        if (!error.isEmpty()) {
            note = Component.literal(error);
        }

        graphics.text(font, font.plainSubstrByWidth(note.getString(), bodyWidth), left, height - 52,
            AdminTheme.ALMOND, false);
    }

    private Button button(Component text, Button.OnPress action, int x, int y, int w) {

        AdminButton.Kind kind = text.equals(label("review")) ? AdminButton.Kind.PRIMARY : AdminButton.Kind.ACTION;
        return addRenderableWidget(new AdminButton(text, action, x, y, w, 20, kind));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config." + key);
    }

    private static String friendly(String id) {

        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        var name = new StringBuilder();
        boolean capitalise = true;
        for (char character : path.toCharArray()) {
            if (capitalise) {
                name.append(Character.toUpperCase(character));
            }
            else {
                name.append(character);
            }

            capitalise = character == ' ';
        }

        return name.toString();
    }

    private static String canonical(String id) {

        return id.contains(":") ? id : "minecraft:" + id;
    }

    private record Entry(String id, String name, String namespace, boolean fallbackEligible, boolean available) {

    }

    private final class Visible {

        private final Entry entry;
        private final int y;

        private Visible(Entry entry, int y) {

            this.entry = entry;
            this.y = y;
        }

        private void create() {

            boolean protectedBiome = entry.id().equals(session.fallback());
            Component action = label(session.allowed(entry.id()) ? "allowed" : "excluded");
            if (protectedBiome) {
                action = label("protected_fallback");
            }

            int controlWidth = Math.min(136, bodyWidth / 2);
            AdminButton.Kind kind = AdminButton.Kind.SWITCH;
            if (protectedBiome) {
                kind = AdminButton.Kind.ACTION;
            }
            var control = addRenderableWidget(new AdminButton(action, this::select,
                left + bodyWidth - controlWidth, y, controlWidth, 20, kind).selected(session.allowed(entry.id())));
            control.active = !protectedBiome && session.generationEditable();
            control.setTooltip(Tooltip.create(Component.literal(entry.name() + "\n" + entry.id())
                .append("\n").append(label("biome_scope"))));
        }

        private void select(Button button) {

            try {
                session.setAllowed(entry.id(), !session.allowed(entry.id()));

                error = "";
            }
            catch (IllegalArgumentException | IllegalStateException exception) {
                error = exception.getMessage();
            }

            rebuildWidgets();
        }

        private void render(GuiGraphicsExtractor graphics) {

            graphics.text(font, font.plainSubstrByWidth(entry.name(), bodyWidth - Math.min(136, bodyWidth / 2) - 8),
                left, y, AdminTheme.PANEL_TEXT, false);
            String id = entry.id();
            if (!entry.available()) {
                id += " " + label("unavailable").getString();
            }

            graphics.text(font, font.plainSubstrByWidth(id, bodyWidth - Math.min(136, bodyWidth / 2) - 8), left, y + 12,
                AdminTheme.PANEL_TEXT, false);
        }
    }
}
