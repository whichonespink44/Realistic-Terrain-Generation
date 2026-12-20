package com.whichonespink.rtg.config.creation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.api.creation.CreationSettingsExtension;
import com.whichonespink.rtg.client.gui.AdminScrollbar;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.GenerationPreset;
import com.whichonespink.rtg.config.ui.ConfigPanel;
import com.whichonespink.rtg.config.ui.ConfigScreen;
import com.whichonespink.rtg.config.ui.GenerationPolicyScreen;
import com.whichonespink.rtg.platform.RtgContributors;

/**
 * Edits RTG layout choices and optional addon sections for the world currently being created.
 *
 * <p>The sliders start from the parent screen's CreationSelection. Done copies the edited values back,
 * while Cancel or closing leaves that selection unchanged. Reset uses the configured world defaults but
 * doesn't write to the config file. Generation presets use a separate draft and join this selection on Done.
 */
public final class CreationSettingsScreen extends Screen implements ConfigPanel {

    private static final int SECTION_GAP = 20;
    private static final CreationSettings.Range[] RANGES = {CreationSettings.BIOME_REGION_SIZE,
        CreationSettings.CONTINENTAL_SIZE, CreationSettings.LAND_OCEAN_BALANCE, CreationSettings.RIVER_SPACING};
    private static final String[] LABELS = {"rtg.creation.biome_region_size", "rtg.creation.continental_size",
        "rtg.creation.land_ocean_balance", "rtg.creation.river_spacing"};
    private final CreateWorldScreen parent;
    private final Map<String, String> addons = new TreeMap<>();
    private final double[] values = new double[4];
    private boolean undergroundRivers;
    private GenerationPolicies generation;
    private GenerationPreset selectedPreset;
    private final List<AbstractWidget> content = new ArrayList<>();
    private final List<Integer> positions = new ArrayList<>();
    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private int generationY;
    private int cardsY;
    private int cardHeight;
    private int customY;
    private int contentWidth;
    private int columnWidth;

    public CreationSettingsScreen(CreateWorldScreen parent) {

        super(Component.translatable("rtg.creation.title"));
        this.parent = parent;
        generation(((CreationSelection) parent).rtg$generation());
        addons.putAll(((CreationSelection) parent).rtg$addons());
        set(((CreationSelection) parent).rtg$creation());
    }

    private void set(CreationSettings settings) {

        values[0] = settings.biomeRegionSize();
        values[1] = settings.continentalSize();
        values[2] = settings.landOceanBalance();
        values[3] = settings.riverSpacing();
        undergroundRivers = settings.undergroundRivers();
    }

    @Override
    protected void init() {

        addRenderableWidget(Button.builder(Component.translatable("rtg.config.general"), this::general)
            .bounds(width - 106, 6, 100, 20).build());
        content.clear();
        positions.clear();
        contentWidth = Math.min(380, width - 40);
        columnWidth = (contentWidth - 10) / 2;
        int left = (width - contentWidth) / 2;
        for (int index = 0; index < 4; index++) {
            addContent(new Slider(index, left, 34 + index * 27));
        }

        addContent(Checkbox.builder(
                Component.translatable("rtg.config.setting.worldgen.world_creation.underground_rivers"), font)
            .pos(left, 139).maxWidth(contentWidth).selected(undergroundRivers)
            .onValueChange(this::undergroundChanged).build());
        addContent(Button.builder(Component.translatable("rtg.creation.reset"), this::reset)
            .bounds(left, 163, contentWidth, 20).build());
        generationY = 183 + SECTION_GAP;
        cardsY = generationY + font.lineHeight + SECTION_GAP;
        int lines = Math.max(
            font.split(Component.translatable("rtg.creation.gameplay_description"), columnWidth - 16).size(),
            font.split(Component.translatable("rtg.creation.director_description"), columnWidth - 16).size());
        cardHeight = 34 + lines * (font.lineHeight + 2);
        addContent(new PresetButton(GenerationPreset.GAMEPLAY_FRIENDLY, left + 5, cardsY + 5));
        addContent(new PresetButton(GenerationPreset.DIRECTORS_CUT, left + columnWidth + 15, cardsY + 5));
        customY = cardsY + cardHeight + SECTION_GAP - 14;
        int customiseY = customY + font.lineHeight + SECTION_GAP;
        addContent(Button.builder(Component.translatable("rtg.creation.customise"), this::presets)
            .bounds(left, customiseY, contentWidth, 20).build());
        int sectionY = customiseY + 28;
        var extensions = RtgContributors.discover("rtg-creation-settings", CreationSettingsExtension.class);
        for (var entry : extensions) {
            var extension = entry.getEntrypoint();
            addContent(Button.builder(extension.titleComponent(), new OpenSection(entry.providerId(), extension))
                .bounds(left, sectionY, contentWidth, 20).build());
            sectionY += 24;
        }

        int previous = scrollbar.value();
        scrollbar.configure(left + contentWidth + 5, 32, Math.max(1, height - 68),
            Math.max(1, height - 68), sectionY - 32);
        scrollbar.setValue(previous);
        positionContent();

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), this::done)
            .bounds(width / 2 - 150, height - 28, 146, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), this::cancel)
            .bounds(width / 2 + 4, height - 28, 146, 20).build());
    }

    private void addContent(AbstractWidget widget) {

        content.add(widget);
        positions.add(widget.getY());
        addRenderableWidget(widget);
    }

    private void positionContent() {

        for (int index = 0; index < content.size(); index++) {
            AbstractWidget widget = content.get(index);
            int y = positions.get(index) - scrollbar.value();
            widget.setY(y);
            widget.visible = y >= 32 && y + widget.getHeight() <= height - 36;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (y >= 32 && y < height - 36 && scrollbar.isActive()) {
            scrollbar.setValue(scrollbar.value() - (int) (vertical * 24));
            positionContent();
            return true;
        }

        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (scrollbar.isActive() && (event.key() == GLFW.GLFW_KEY_PAGE_DOWN || event.key() == GLFW.GLFW_KEY_PAGE_UP)) {
            int direction = event.key() == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1;
            scrollbar.setValue(scrollbar.value() + direction * Math.max(24, height - 100));
            positionContent();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (scrollbar.mouseClicked(event)) {
            positionContent();
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (scrollbar.mouseDragged(event)) {
            positionContent();
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        boolean handled = scrollbar.mouseReleased(event);
        return super.mouseReleased(event) || handled;
    }

    private final class PresetButton extends Button {

        private final GenerationPreset preset;

        private PresetButton(GenerationPreset preset, int x, int y) {

            super(x, y, columnWidth - 10, 20, GenerationPolicyScreen.presetName(preset.policies()),
                CreationSettingsScreen.this::selectPreset, DEFAULT_NARRATION);
            this.preset = preset;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

            boolean selected = preset == selectedPreset;
            int background = selected ? 0xff303030 : 0xff666666;
            int border = selected ? 0xffa8c48b : 0xff999999;
            if (isHoveredOrFocused()) {
                border = 0xffffffff;
            }

            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), background);
            graphics.outline(getX(), getY(), getWidth(), getHeight(), border);
            graphics.centeredText(font, getMessage(), getX() + getWidth() / 2, getY() + 6, 0xffffffff);
        }
    }

    private void selectPreset(Button button) {

        generation(((PresetButton) button).preset.applyTo(generation));
    }

    private final class OpenSection implements Button.OnPress {

        private final String id;
        private final CreationSettingsExtension extension;

        private OpenSection(String id, CreationSettingsExtension extension) {

            this.id = id;
            this.extension = extension;
        }

        @Override
        public void onPress(Button button) {

            JsonObject settings;
            if (addons.containsKey(id)) {
                settings = JsonParser.parseString(addons.get(id)).getAsJsonObject();
            }
            else {
                settings = extension.defaults();
            }

            minecraft.setScreenAndShow(extension.screen(CreationSettingsScreen.this, settings, this::accept));
        }

        private void accept(JsonObject settings) {

            addons.put(id, settings.toString());
        }
    }

    private void undergroundChanged(Checkbox checkbox, boolean selected) {

        undergroundRivers = selected;
    }

    private void general(Button button) {

        ConfigScreen.open(this);
    }

    private void presets(Button button) {

        minecraft.setScreenAndShow(new GenerationPolicyScreen(this,
            Component.translatable("rtg.generation.creation"), generation, this::generation));
    }

    private void generation(GenerationPolicies policies) {

        generation = policies;
        selectedPreset = GenerationPreset.identify(policies);
    }

    private void reset(Button button) {

        set(WorldgenConfig.current().worldCreation());
        rebuildWidgets();
    }

    private void done(Button button) {

        ((CreationSelection) parent).rtg$generation(generation);
        ((CreationSelection) parent).rtg$addons(addons);
        ((CreationSelection) parent).rtg$creation(
            new CreationSettings(values[0], values[1], values[2], values[3], undergroundRivers));
        onClose();
    }

    private void cancel(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        minecraft.setScreenAndShow(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.enableScissor(0, 32, width, height - 36);
        int left = (width - contentWidth) / 2;
        int offset = scrollbar.value();
        graphics.centeredText(font, Component.translatable("rtg.generation.creation"), width / 2, generationY - offset,
            0xffffffff);
        renderCard(graphics, left, "rtg.creation.gameplay_description", GenerationPreset.GAMEPLAY_FRIENDLY);
        renderCard(graphics, left + columnWidth + 10, "rtg.creation.director_description",
            GenerationPreset.DIRECTORS_CUT);
        if (selectedPreset == GenerationPreset.CUSTOM) {
            graphics.centeredText(font, Component.translatable("rtg.creation.custom_settings"), width / 2,
                customY - offset, 0xffffffff);
        }

        graphics.disableScissor();
        scrollbar.render(graphics, mouseX, mouseY);
        graphics.centeredText(font, title, width / 2, 15, 0xffffffff);
    }

    private void renderCard(GuiGraphicsExtractor graphics, int x, String description, GenerationPreset preset) {

        int y = cardsY - scrollbar.value();
        graphics.outline(x, y, columnWidth, cardHeight, preset == selectedPreset ? 0xffa8c48b : 0xff777777);
        int textY = y + 30;
        for (var line : font.split(Component.translatable(description), columnWidth - 16)) {
            graphics.text(font, line, x + 8, textY, 0xffdddddd, false);
            textY += font.lineHeight + 2;
        }
    }

    private final class Slider extends AbstractSliderButton {

        private final int index;

        Slider(int index, int x, int y) {

            super(x, y, contentWidth, 20, Component.empty(),
                (values[index] - RANGES[index].minimum()) / (RANGES[index].maximum() - RANGES[index].minimum()));
            this.index = index;
            setTooltip(Tooltip.create(Component.translatable(LABELS[index] + ".help")));
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.translatable(LABELS[index], String.format(Locale.ROOT, "%.2f", values[index])));
        }

        @Override
        protected void applyValue() {

            var range = RANGES[index];
            values[index] = Math.round((range.minimum() + value * (range.maximum() - range.minimum())) * 100) / 100.0;
            updateMessage();
        }
    }
}
