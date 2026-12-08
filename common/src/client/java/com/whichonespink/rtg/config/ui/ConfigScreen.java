package com.whichonespink.rtg.config.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminScrollbar;
import com.whichonespink.rtg.client.gui.AdminTheme;
import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.ConfigSettings;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Coordinates the configuration editor and its shared unsaved session.
 *
 * <p>World defaults, generation controls and client settings are rendered here. Biome exclusions and
 * colours use dedicated screens with the same session and navigation actions, so changing tabs doesn't
 * lose pending edits.
 *
 * <p>ConfigEditingSession owns validation and file persistence. This screen handles review, conflict
 * choices, save results and exit confirmation, then refreshes local colours after a colour file is saved.
 * Local defaults remain editable while connected; Current World uses a separate server-authorized editor.
 * Opening failures show an error
 * screen instead of creating a partially loaded editor.
 */
public final class ConfigScreen extends AdminScreen implements ConfigPanel {

    private static final List<String> CATEGORIES = List.of("world", "generation", "colours", "client");
    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private final Screen parent;
    private final ConfigEditingSession session;
    private final Map<String, Integer> positions = new HashMap<>();
    private final List<ConfigSettingRow> rows = new ArrayList<>();
    private String category = "world";
    private String query = "";
    private Component status = Component.empty();
    private List<ConfigSetting> filtered = List.of();
    private Button saveButton;
    private Button invalidButton;
    private boolean confirmingExit;
    private String conflict;
    private String restoreFocus;
    private String resetTarget;
    private BiomeExclusionScreen biomeScreen;
    private ColourConfigScreen colourScreen;
    private int left;
    private int bodyWidth;
    private int first;
    private int capacity;
    private int contentTop;
    private String topic = "structures";

    private ConfigScreen(Screen parent, ConfigEditingSession session) {

        super(label("title"));
        this.parent = parent;
        this.session = session;
    }

    public static void open(Screen parent) {

        Minecraft.getInstance().setScreenAndShow(create(parent));
    }

    public static Screen create(Screen parent) {

        Minecraft client = Minecraft.getInstance();
        ColourPreview.clear();
        try {
            var session = new ConfigEditingSession(RtgPlatform.getConfigDir().resolve("rtg"), true);
            return new ConfigScreen(parent, session);
        }
        catch (IOException exception) {
            Rtg.LOGGER.error("Could not open configuration editor", exception);
            return new ErrorScreen(parent, exception.getMessage());
        }
    }

    @Override
    public int modalTop() {

        return contentTop - (height < 360 ? 28 : 40);
    }

    @Override
    protected void init() {

        rows.clear();
        if (conflict != null) {
            button("file_value", this::keepFile, width / 2 - 145, height / 2, 92)
                .setTooltip(Tooltip.create(Component.literal(conflict + "\n" + session.conflictValue(conflict))));
            button("your_edit", this::keepDraft, width / 2 - 47, height / 2, 94)
                .setTooltip(Tooltip.create(Component.literal(conflict + "\n" + session.conflictDraftValue(conflict))));
            button("keep", this::cancelConflict, width / 2 + 53, height / 2, 92);
            return;
        }

        if (confirmingExit) {
            button("save", this::saveAndClose, width / 2 - 145, height / 2, 92)
                .active = session.firstInvalid() == null && session.colourWarnings().isEmpty();
            button("discard", this::discardAndClose, width / 2 - 47, height / 2, 94);
            button("keep", this::keepEditing, width / 2 + 53, height / 2, 92);
            return;
        }

        left = 24;
        bodyWidth = width - 48;
        var secondary = List.<ConfigNavigation.Item>of();
        if (category.equals("generation")) {
            secondary = generationNavigation();
        }

        int toolbar = ConfigNavigation.build(width, height, navigation(), category, secondary, topic,
            this::addRenderableWidget);
        button("reset_section", this::requestReset, width - 154, toolbar, 130).active =
            category.equals("client") || session.generationEditable();
        contentTop = toolbar + (height < 360 ? 28 : 40);
        filtered = matching();
        int columns = category.equals("world") && width >= 560 ? 2 : 1;
        int rowHeight = category.equals("world") && session.generationEditable() ? 104 : 60;
        capacity = Math.max(1, (height - contentTop - 58) / rowHeight) * columns;
        first = Math.min(positions.getOrDefault(positionKey(), 0), Math.max(0, filtered.size() - capacity));
        int rowWidth = (bodyWidth - (columns - 1) * 24) / columns;
        for (int index = first; index < Math.min(filtered.size(), first + capacity); index++) {
            int slot = index - first;
            var row = new ConfigSettingRow(session, font, filtered.get(index),
                left + (slot % columns) * (rowWidth + 24),
                contentTop + (slot / columns) * rowHeight, rowWidth);
            rows.add(row);
            row.create(this::addRenderableWidget, this::setFocused, this::updateValidation,
                this::refreshSetting, filtered.get(index).id().equals(restoreFocus));
        }

        scrollbar.configure(width - 12, contentTop, Math.max(12, height - contentTop - 58),
            capacity, filtered.size());
        scrollbar.setValue(first);
        int footer = height - 28;
        int third = (bodyWidth - 8) / 3;
        saveButton = button("review", this::save, left, footer, third);
        button("discard", this::discardAll, left + third + 4, footer, third);
        button("done", this::done, left + 2 * (third + 4), footer, third);
        invalidButton = button("invalid_link", this::showInvalid, left, height - 54,
            bodyWidth);
        updateValidation();
        if (session.firstInvalid() == null && session.colourWarnings().isEmpty()
            && !status.getString().isBlank()) {
            button("details", this::showStatus, left, height - 54, bodyWidth)
                .setTooltip(Tooltip.create(status));
        }
    }

    List<ConfigNavigation.Item> navigation() {

        var entries = new ArrayList<ConfigNavigation.Item>();
        for (String target : CATEGORIES) {
            entries.add(new ConfigNavigation.Item(target, label(target), new Navigation(target)::select));
        }

        if (minecraft.getConnection() != null) {
            entries.add(2, new ConfigNavigation.Item("current", Component.translatable("rtg.generation.current"),
                this::currentWorld));
        }

        return entries;
    }

    private void currentWorld(Button button) {

        GenerationPolicyScreen.openCurrent(this);
    }

    private void presets(Button button) {

        try {
            minecraft.setScreenAndShow(new GenerationPolicyScreen(this,
                Component.translatable("rtg.generation.defaults"), session.generation(), session::generation));
        }
        catch (IOException exception) {
            minecraft.setScreenAndShow(new ErrorScreen(this, exception.getMessage()));
        }
    }

    List<ConfigNavigation.Item> generationNavigation() {

        var entries = new ArrayList<ConfigNavigation.Item>();
        for (String id : List.of("structures", "springs", "vegetation", "ground", "snow")) {
            entries.add(new ConfigNavigation.Item(id, label("topic." + id), new Topic(id)::select));
        }

        entries.add(
            new ConfigNavigation.Item("presets", Component.translatable("rtg.generation.presets"), this::presets));
        entries.add(new ConfigNavigation.Item("exclusions", label("biomes"), this::openBiomes));
        entries.add(new ConfigNavigation.Item("regional", Component.translatable("rtg.regional.title"),
            this::regional));
        return entries;
    }

    private void regional(Button button) {

        if (!session.generationEditable()) {
            return;
        }

        try {
            minecraft.setScreenAndShow(new RegionalDecorationScreen(this, session.regionalDecoration(),
                session::regionalDecoration));
        }
        catch (IOException exception) {
            minecraft.setScreenAndShow(new ErrorScreen(this, exception.getMessage()));
        }
    }

    void home(Button button) {

        new Navigation("world").select(button);
    }

    void generation(Button button) {

        new Navigation("generation").select(button);
    }

    void discardAll(Button button) {

        Screen origin = minecraft.gui.screen();
        minecraft.setScreenAndShow(new ConfigConfirmScreen(origin, this::confirmDiscard,
            label("discard_title"), label("discard_help"), label("discard")));
    }

    private void confirmDiscard(boolean confirmed) {

        if (confirmed) {
            discard(null);
            if (category.equals("colours")) {
                openColours(null);
            }
            else {
                minecraft.setScreenAndShow(this);
            }
        }
    }

    private static String topic(ConfigSetting setting) {

        String id = setting.id();
        if (id.contains("structures.")) {
            return "structures";
        }

        if (id.contains("spring") || id.contains("lava_lakes")) {
            return "springs";
        }

        if (id.contains("azalea")) {
            return "vegetation";
        }

        if (id.contains("snow") || id.contains("icebergs")) {
            return "snow";
        }

        return "ground";
    }

    private final class Topic {

        private final String id;

        private Topic(String id) {

            this.id = id;
        }

        private void select(Button button) {

            topic = id;
            new Navigation("generation").select(button);
        }
    }

    private void showStatus(Button button) {

        minecraft.setScreenAndShow(new ConfigDetailsScreen(this, status));
    }

    private List<ConfigSetting> matching() {

        var found = new ArrayList<ConfigSetting>();
        String needle = query.toLowerCase(Locale.ROOT).strip();
        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (needle.isEmpty()) {
                if (setting.category().equals(category)
                    && (!category.equals("generation") || topic(setting).equals(topic))) {
                    found.add(setting);
                }
            }
            else {
                String title = Component.translatable(setting.translation()).getString();
                if (title.toLowerCase(Locale.ROOT).contains(needle)) {
                    found.add(setting);
                }
            }
        }

        return found;
    }

    private String positionKey() {

        return category + ":" + topic + ":" + query;
    }

    void openColours(Button button) {

        category = "colours";

        if (colourScreen == null) {
            colourScreen = new ColourConfigScreen(this, session);
        }

        minecraft.setScreenAndShow(colourScreen);
    }

    void openBiomes(Button button) {

        category = "generation";

        if (biomeScreen == null) {
            biomeScreen = new BiomeExclusionScreen(this, session);
        }

        if (!query.isBlank()) {
            biomeScreen.search(query);
        }

        minecraft.setScreenAndShow(biomeScreen);
    }

    private void requestReset(Button button) {

        resetTarget = category;
        minecraft.setScreenAndShow(new ResetConfirmation(this, resetTarget));
    }

    private void confirmReset(boolean confirmed) {

        if (confirmed) {
            if (resetTarget.equals("generation")) {
                for (ConfigSetting setting : ConfigSettings.ALL) {
                    if (setting.category().equals("generation") && topic(setting).equals(topic)) {
                        session.reset(setting);
                    }
                }
            }
            else {
                session.resetSection(resetTarget);
            }

            biomeScreen = null;
            status = label("reset_pending");
        }

        minecraft.setScreenAndShow(this);
    }

    private void scroll(int amount) {

        positions.put(positionKey(), Math.clamp(first + amount, 0, Math.max(0, filtered.size() - capacity)));
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (browsing() && (event.key() == GLFW.GLFW_KEY_PAGE_UP || event.key() == GLFW.GLFW_KEY_PAGE_DOWN)) {
            scroll(event.key() == GLFW.GLFW_KEY_PAGE_UP ? -capacity : capacity);
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (conflict == null && !confirmingExit && x >= left && y >= contentTop && y < height - 60 && vertical != 0) {
            scroll(vertical > 0 ? -1 : 1);
            return true;
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    private boolean browsing() {

        return conflict == null && !confirmingExit;
    }

    private void scrollFromThumb() {

        if (scrollbar.value() != first) {
            positions.put(positionKey(), scrollbar.value());
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (browsing() && scrollbar.mouseClicked(event)) {
            scrollFromThumb();
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (browsing() && scrollbar.mouseDragged(event)) {
            scrollFromThumb();
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        boolean handled = scrollbar.mouseReleased(event);
        return super.mouseReleased(event) || handled;
    }

    private void refreshSetting(String id) {

        restoreFocus = id;
        rebuildWidgets();
    }

    private void updateValidation() {

        if (!confirmingExit && saveButton != null) {
            saveButton.active = session.isDirty() && session.firstInvalid() == null && session.colourWarnings().isEmpty();
            invalidButton.visible = session.firstInvalid() != null || !session.colourWarnings().isEmpty();
            if (!status.getString().isBlank()) {
                saveButton.setTooltip(Tooltip.create(status));
            }

            for (ConfigSettingRow row : rows) {
                row.updateValidation();
            }
        }
    }

    private void showInvalid(Button button) {

        if (!session.colourWarnings().isEmpty()) {
            openColours(button);
            colourScreen.showInvalid();
            minecraft.setScreenAndShow(colourScreen);
            return;
        }

        ConfigSetting setting = session.firstInvalid();
        if (setting != null) {
            category = setting.category();
            query = Component.translatable(setting.translation()).getString();
            positions.put(positionKey(), 0);
            rebuildWidgets();
        }
    }

    private boolean saveChanges() {

        var result = session.save();
        if (result.successful()) {
            status = label("saved");
            if (result.savedFiles().contains("worldgen")) {
                WorldgenConfig.load();
            }

            try {
                if (result.savedFiles().contains("biome-colours")) {
                    BiomeColourClient.reloadLocalPalette();
                    ColourPreview.clear();
                }
            }
            catch (RuntimeException exception) {
                status = Component.translatable("rtg.config.colour.refresh_failed", exception.getMessage());
                return false;
            }

            return true;
        }

        if (!result.conflicts().isEmpty()) {
            status = Component.translatable("rtg.config.conflict", String.join(", ", result.conflicts()));
            conflict = result.conflicts().getFirst();
        }
        else if (!result.savedFiles().isEmpty()) {
            status = Component.translatable("rtg.config.partial", String.join(", ", result.savedFiles()),
                result.error());
        }
        else {
            status = Component.translatable("rtg.config.error", result.error());
        }

        return false;
    }

    private void keepFile(Button button) {

        resolveConflict(false);
    }

    private void keepDraft(Button button) {

        resolveConflict(true);
    }

    private void resolveConflict(boolean keepDraft) {

        try {
            session.resolve(conflict, keepDraft);
            status = label("resolved");
        }
        catch (IOException exception) {
            status = Component.translatable("rtg.config.error", exception.getMessage());
        }

        conflict = null;
        confirmingExit = false;
        rebuildWidgets();
    }

    private void cancelConflict(Button button) {

        conflict = null;
        confirmingExit = false;
        rebuildWidgets();
    }

    private void save(Button button) {

        review(this);
    }

    void review(Screen origin) {

        minecraft.setScreenAndShow(new ConfigReviewScreen(origin, this, session));
    }

    void commit(Screen origin) {

        if (saveChanges()) {
            if (origin instanceof ColourConfigScreen colours) {
                colours.saved();
            }

            minecraft.setScreenAndShow(origin);
        }
        else {
            minecraft.setScreenAndShow(this);
        }
    }

    private void discard(Button button) {

        try {
            session.discard();
            biomeScreen = null;
            colourScreen = null;
            BiomeColourClient.reloadLocalPalette();
            ColourPreview.clear();
            status = Component.empty();
        }
        catch (IOException exception) {
            status = Component.translatable("rtg.config.error", exception.getMessage());
        }
        catch (RuntimeException exception) {
            status = Component.translatable("rtg.config.colour.restore_failed", exception.getMessage());
        }

        rebuildWidgets();
    }

    private void done(Button button) {

        onClose();
    }

    private void saveAndClose(Button button) {

        if (saveChanges()) {
            ColourPreview.clear();
            minecraft.setScreenAndShow(parent);
        }
        else {
            confirmingExit = false;
            rebuildWidgets();
        }
    }

    private void discardAndClose(Button button) {

        // Closing abandons the session without writing or parsing an externally damaged file.
        ColourPreview.clear();
        minecraft.setScreenAndShow(parent);
    }

    private void keepEditing(Button button) {

        confirmingExit = false;
        rebuildWidgets();
    }

    @Override
    public void onClose() {

        if (conflict != null) {
            cancelConflict(null);
        }
        else if (confirmingExit) {
            confirmingExit = false;
            rebuildWidgets();
        }
        else if (session.isDirty()) {
            confirmingExit = true;
            rebuildWidgets();
        }
        else {
            ColourPreview.clear();
            minecraft.setScreenAndShow(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {

        return true;
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {

        if (browsing()) {
            for (ConfigSettingRow row : rows) {
                row.renderPanel(graphics);
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.text(font, title, 16, 11, AdminTheme.ALMOND, false);
        if (browsing()) {
            graphics.text(font, font.plainSubstrByWidth(label("scope." + category).getString(),
                Math.max(60, bodyWidth - 140)), left, contentTop - (height < 360 ? 22 : 34), AdminTheme.ALMOND, false);
        }

        if (conflict != null) {
            drawWrapped(graphics, label("conflict_title"), 12, height / 2 - 58, width - 24, 2, AdminTheme.ALMOND);
            graphics.centeredText(font, font.plainSubstrByWidth(conflict, width - 20), width / 2,
                height / 2 - 24, 0xffffcc88);
            String fileValue = label("file_value").getString() + ": " + session.conflictValue(conflict);
            drawWrapped(graphics, Component.literal(fileValue), 12, height / 2 + 30, width - 24, 2, AdminTheme.ALMOND);
            String draftValue = label("your_edit").getString() + ": " + session.conflictDraftValue(conflict);
            drawWrapped(graphics, Component.literal(draftValue), 12, height / 2 + 54, width - 24, 2, AdminTheme.ALMOND);
            return;
        }

        if (confirmingExit) {
            graphics.centeredText(font, label("confirm"), width / 2, height / 2 - 30, AdminTheme.ALMOND);
            return;
        }

        scrollbar.render(graphics, mouseX, mouseY);
        for (ConfigSettingRow row : rows) {
            row.render(graphics, !query.isBlank());
        }

        if (filtered.isEmpty()) {
            Component message = label("empty");
            if (category.equals("colours") && query.isBlank()) {
                message = label("colour.intro");
            }

            graphics.text(font, font.plainSubstrByWidth(message.getString(), bodyWidth), left, 110, AdminTheme.ALMOND,
                false);
        }

        if (height >= 360) {
            Component summary = status;
            if (summary.getString().isBlank()) {
                summary = Component.translatable("rtg.config.change_count", session.changes().size());
            }

            graphics.text(font, font.plainSubstrByWidth(summary.getString(), bodyWidth), left, height - 67,
                AdminTheme.ALMOND, false);
        }
    }

    private void drawWrapped(GuiGraphicsExtractor graphics, Component text, int x, int y, int available,
                             int maximumLines, int colour) {

        var lines = font.split(text, available);
        for (int index = 0; index < Math.min(lines.size(), maximumLines); index++) {
            graphics.text(font, lines.get(index), x, y + index * 10, colour, false);
        }
    }

    private Button button(String key, Button.OnPress action, int x, int y, int w) {

        AdminButton.Kind kind = (key.equals("save") || key.equals(
            "review")) ? AdminButton.Kind.PRIMARY : AdminButton.Kind.ACTION;
        return addRenderableWidget(new AdminButton(label(key), action, x, y, w, 20, kind));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config." + key);
    }

    private final class Navigation {

        private final String category;

        private Navigation(String category) {

            this.category = category;
        }

        private void select(Button button) {

            ConfigScreen.this.category = category;
            query = "";
            if (category.equals("colours")) {
                openColours(button);
            }
            else if (minecraft.gui.screen() == ConfigScreen.this) {
                rebuildWidgets();
            }
            else {
                minecraft.setScreenAndShow(ConfigScreen.this);
            }
        }
    }

    private static final class ResetConfirmation extends ConfigConfirmScreen {

        private ResetConfirmation(ConfigScreen owner, String section) {

            super(owner, owner::confirmReset, Component.translatable("rtg.config.reset_title", label(section)),
                Component.translatable("rtg.config.reset_details." + section));
        }
    }

    private static final class ErrorScreen extends AdminScreen implements ConfigPanel {

        private final Screen parent;
        private final String error;

        private ErrorScreen(Screen parent, String error) {

            super(Component.translatable("rtg.config.open_error", error));
            this.parent = parent;
            this.error = error;
        }

        @Override
        protected void init() {

            addRenderableWidget(new AdminButton(label("done"), this::done, width / 2 - 60,
                height - 28, 120, 20, AdminButton.Kind.ACTION));
        }

        private void done(Button button) {

            onClose();
        }

        @Override
        public void onClose() {

            minecraft.setScreenAndShow(parent);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

            super.extractRenderState(graphics, x, y, delta);
            graphics.centeredText(font, label("title"), width / 2, 12, AdminTheme.ALMOND);
            var lines = font.split(Component.translatable("rtg.config.open_error", error), width - 24);
            for (int index = 0; index < Math.min(lines.size(), (height - 72) / 12); index++) {
                graphics.text(font, lines.get(index), 12, 40 + index * 12, 0xffff7777, false);
            }
        }
    }
}
