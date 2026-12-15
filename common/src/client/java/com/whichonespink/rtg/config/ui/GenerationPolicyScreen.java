package com.whichonespink.rtg.config.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ServiceLoader;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminTheme;
import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.ConfigSettings;
import com.whichonespink.rtg.config.DecorationRegionSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.GenerationPreset;
import com.whichonespink.rtg.config.network.ClientGenerationNetworking;
import com.whichonespink.rtg.config.network.GenerationProtocol;

/**
 * A policy draft shared by world creation, defaults and the optional server editor.
 */
public final class GenerationPolicyScreen extends AdminScreen implements ConfigPanel {

    private static final AtomicInteger REQUESTS = new AtomicInteger();
    private static final ClientGenerationNetworking NETWORK = ServiceLoader.load(ClientGenerationNetworking.class)
        .findFirst().orElseThrow();
    private static final List<String> SECTIONS = List.of("structures", "springs", "vegetation", "ground", "snow");
    private final Screen parent;
    private final Consumer<GenerationPolicies> accept;
    private final ClientPacketListener connection;
    private GenerationPolicies original;
    private GenerationPolicies active;
    private GenerationPolicies draft;
    private String revision = "";
    private String section = "structures";
    private String status = "";
    private boolean editable;
    private boolean reviewing;
    private boolean started;
    private boolean waiting;
    private long deadline;
    private int requestId;
    private int page;
    private int pages;

    public GenerationPolicyScreen(Screen parent, Component title, GenerationPolicies policies,
                                  Consumer<GenerationPolicies> accept) {

        super(title);
        this.parent = parent;
        this.accept = accept;
        connection = Minecraft.getInstance().getConnection();
        original = policies;
        draft = policies;
        editable = accept != null;
    }

    public static void register() {

        NETWORK.register();
    }

    public static void openCurrent(Screen parent) {

        Minecraft.getInstance().setScreenAndShow(new GenerationPolicyScreen(parent, label("current"), null, null));
    }

    public static Component presetName(GenerationPolicies policies) {

        return label("preset." + GenerationPreset.identify(policies).name().toLowerCase(Locale.ROOT));
    }

    public static void receive(GenerationProtocol.Response response) {

        var client = Minecraft.getInstance();
        if (client.gui.screen() instanceof GenerationPolicyScreen screen && screen.waiting
            && screen.requestId == response.id() && screen.connection == client.getConnection()) {
            screen.received(response);
        }
    }

    private void received(GenerationProtocol.Response response) {

        waiting = false;
        status = response.status();
        try {
            if (!response.saved().isEmpty()) {
                var saved = GenerationPolicies.fromJson(JsonParser.parseString(response.saved()).getAsJsonObject());
                active = GenerationPolicies.fromJson(JsonParser.parseString(response.active()).getAsJsonObject());
                editable = response.editable();
                if (status.equals("loaded") || status.equals("saved")) {
                    original = saved;
                    draft = saved;
                    revision = response.revision();
                    reviewing = false;
                    page = 0;
                }
            }
            else {
                editable = false;
            }
        }
        catch (IOException | RuntimeException exception) {
            status = "failed";
            editable = false;
        }

        rebuildWidgets();
    }

    private void request(boolean save) {

        if (connection == null || connection != minecraft.getConnection() || !NETWORK.available()) {
            status = "unavailable";
            editable = false;
            return;
        }

        waiting = true;
        status = "loading";
        deadline = System.currentTimeMillis() + 10000;
        requestId = REQUESTS.incrementAndGet();
        NETWORK.send(new GenerationProtocol.Request(requestId, revision, save ? draft.toJson().toString() : ""));
    }

    @Override
    protected void init() {

        if (accept == null && !started) {
            started = true;
            request(false);
        }

        int left = 16;
        int body = width - 32;
        if (draft != null) {
            if (!reviewing) {
                int half = (body - 4) / 2;
                var friendly = action(label("preset.gameplay_friendly"), this::gameplay, left, 54, half);
                friendly.active = editable && !waiting;
                friendly.setTooltip(Tooltip.create(label("preset.gameplay_friendly.help")));
                var director = action(label("preset.directors_cut"), this::director, left + half + 4, 54, half);
                director.active = editable && !waiting;
                director.setTooltip(Tooltip.create(label("preset.directors_cut.help")));
                int tabWidth = (body - 4 * (SECTIONS.size() - 1)) / SECTIONS.size();
                for (int i = 0; i < SECTIONS.size(); i++) {
                    String target = SECTIONS.get(i);
                    var tab = new AdminButton(Component.translatable("rtg.config.topic." + target),
                        new Section(target)::select, left + i * (tabWidth + 4), 80, tabWidth, 20, AdminButton.Kind.TAB);
                    addRenderableWidget(tab.selected(section.equals(target)));
                }
            }

            var rows = new ArrayList<ConfigSetting>();
            for (ConfigSetting setting : ConfigSettings.ALL) {
                if (!setting.category().equals("generation")) {
                    continue;
                }

                boolean include = topic(setting).equals(section);
                if (reviewing) {
                    include = value(original, setting) != value(draft, setting);
                }

                if (include) {
                    rows.add(setting);
                }
            }

            boolean regionalChanged = !original.regionalDecoration().equals(draft.regionalDecoration());
            if (!reviewing || regionalChanged) {
                var regional = action(Component.translatable("rtg.regional.title"), this::regional,
                    left, reviewing ? 58 : 108, body);
                regional.active = !waiting;
                regional.setTooltip(Tooltip.create(Component.translatable("rtg.regional.help")));
            }

            int top = 134;
            if (reviewing) {
                top = regionalChanged ? 84 : 58;
            }

            int capacity = Math.max(1, (height - top - 96) / 26);
            pages = Math.max(1, (rows.size() + capacity - 1) / capacity);
            page = Math.min(page, pages - 1);
            var visible = rows.subList(page * capacity, Math.min(rows.size(), (page + 1) * capacity));
            for (int i = 0; i < visible.size(); i++) {
                ConfigSetting setting = visible.get(i);
                var text = Component.translatable(setting.translation()).append(": ");
                if (reviewing) {
                    text.append(display(original, setting)).append(" -> ").append(display(draft, setting));
                }
                else {
                    text.append(display(draft, setting));
                }

                var row = action(text, new Toggle(setting)::toggle, left, top + i * 26, body);
                row.setTooltip(Tooltip.create(text.copy().append("\n")
                    .append(Component.translatable(setting.translation() + ".help"))));
                row.active = !reviewing && editable && !waiting;
            }

            action(Component.literal("<"), this::previous, left, height - 82, 30).active = page > 0;
            action(Component.literal(">"), this::next, left + 34, height - 82, 30).active = page + 1 < pages;
            if (!reviewing) {
                action(Component.translatable("rtg.config.reset_section"), this::reset, width - 146, height - 82, 130)
                    .active = editable && !waiting;
            }

            action(label(reviewing ? "save" : "review"), this::reviewOrSave, left, height - 28, (body - 4) / 2)
                .active = editable && !waiting && !draft.equals(original);
        }

        if (accept == null) {
            action(label("reload"), this::reload, width - 106, 8, 90).active = !waiting;
        }

        action(Component.translatable(reviewing ? "gui.back" : "gui.done"), this::back,
            width / 2 + 2, height - 28, (body - 4) / 2);
    }

    private void regional(Button button) {

        if (reviewing) {
            var text = Component.translatable("rtg.regional.title").append("\n")
                .append(original.regionalDecoration().toJson().toString()).append("\n -> \n")
                .append(draft.regionalDecoration().toJson().toString());
            minecraft.setScreenAndShow(new ConfigDetailsScreen(this, text));
        }
        else {
            minecraft.setScreenAndShow(new RegionalDecorationScreen(this, draft.regionalDecoration(),
                editable ? this::regionalChanged : null));
        }
    }

    private void regionalChanged(DecorationRegionSettings settings) {

        JsonObject values = draft.toJson();
        values.add("regional_decoration", settings.toJson());
        setDraft(values);
    }

    private static String topic(ConfigSetting setting) {

        String key = setting.key();
        if (key.startsWith("structures.")) {
            return "structures";
        }

        if (key.contains("spring") || key.contains("lava_lakes")) {
            return "springs";
        }

        if (key.contains("azalea")) {
            return "vegetation";
        }

        if (key.contains("snow") || key.contains("iceberg")) {
            return "snow";
        }

        return "ground";
    }

    private static boolean value(GenerationPolicies policies, ConfigSetting setting) {

        return policies.toJson().getAsJsonObject(setting.path().getFirst()).get(
            setting.path().getLast()).getAsBoolean();
    }

    private static Component display(GenerationPolicies policies, ConfigSetting setting) {

        return Component.translatable(
            value(policies, setting) != setting.inverted() ? "rtg.config.on" : "rtg.config.off");
    }

    private Button action(Component label, Button.OnPress press, int x, int y, int size) {

        return addRenderableWidget(new AdminButton(label, press, x, y, size, 20, AdminButton.Kind.ACTION));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.generation." + key);
    }

    private final class Section {

        private final String target;

        private Section(String target) {

            this.target = target;
        }

        private void select(Button button) {

            section = target;
            page = 0;
            rebuildWidgets();
        }
    }

    private final class Toggle {

        private final ConfigSetting setting;

        private Toggle(ConfigSetting setting) {

            this.setting = setting;
        }

        private void toggle(Button button) {

            JsonObject values = draft.toJson();
            values.getAsJsonObject(setting.path().getFirst()).addProperty(setting.path().getLast(),
                !value(draft, setting));
            setDraft(values);
        }
    }

    private void setDraft(JsonObject values) {

        try {
            draft = GenerationPolicies.fromJson(values);
        }
        catch (IOException exception) {
            throw new IllegalStateException(exception);
        }

        rebuildWidgets();
    }

    private void gameplay(Button button) {

        draft = GenerationPolicies.gameplayFriendly();
        rebuildWidgets();
    }

    private void director(Button button) {

        draft = GenerationPolicies.directorsCut();
        rebuildWidgets();
    }

    private void reset(Button button) {

        JsonObject values = draft.toJson();
        JsonObject defaults = GenerationPolicies.gameplayFriendly().toJson();
        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.category().equals("generation") && topic(setting).equals(section)) {
                String group = setting.path().getFirst();
                String key = setting.path().getLast();
                values.getAsJsonObject(group).add(key, defaults.getAsJsonObject(group).get(key));
            }
        }

        setDraft(values);
    }

    private void reviewOrSave(Button button) {

        if (!reviewing) {
            reviewing = true;
            page = 0;
        }
        else if (accept != null) {
            accept.accept(draft);
            original = draft;
            minecraft.setScreenAndShow(parent);
            return;
        }
        else {
            request(true);
        }

        rebuildWidgets();
    }

    private void reload(Button button) {

        minecraft.setScreenAndShow(new ConfigConfirmScreen(this, this::confirmReload,
            label("reload"), label("reload_help"), label("reload")));
    }

    private void confirmReload(boolean confirmed) {

        minecraft.setScreenAndShow(this);
        if (confirmed) {
            request(false);
            rebuildWidgets();
        }
    }

    private void previous(Button button) {

        page--;
        rebuildWidgets();
    }

    private void next(Button button) {

        page++;
        rebuildWidgets();
    }

    private void back(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        if (waiting) {
            return;
        }

        if (reviewing) {
            reviewing = false;
            page = 0;
            rebuildWidgets();
        }
        else if (draft != null && !draft.equals(original)) {
            minecraft.setScreenAndShow(new ConfigConfirmScreen(this, this::discard,
                Component.translatable("rtg.config.discard_title"), Component.translatable("rtg.config.discard_help"),
                Component.translatable("rtg.config.discard")));
        }
        else {
            minecraft.setScreenAndShow(parent);
        }
    }

    private void discard(boolean confirmed) {

        minecraft.setScreenAndShow(confirmed ? parent : this);
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void tick() {

        if (waiting && System.currentTimeMillis() > deadline) {
            waiting = false;
            status = "timeout";
            rebuildWidgets();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.text(font, title, 16, 12, AdminTheme.ALMOND, false);
        if (draft != null) {
            Component heading = reviewing ? label("review") : label("selection").copy().append(presetName(draft));
            graphics.text(font, heading, 16, 36, AdminTheme.ALMOND, false);
            graphics.text(font, Component.literal((page + 1) + " / " + pages), 86, height - 76, AdminTheme.ALMOND,
                false);
        }

        Component help = label(accept == null ? "world_help" : "draft_help");
        if (accept == null && draft != null && !editable) {
            help = label("readonly");
        }
        else if (active != null && original != null && !active.equals(original)) {
            help = label("pending");
        }

        graphics.text(font, font.plainSubstrByWidth(help.getString(), width - 32), 16, height - 52, AdminTheme.ALMOND,
            false);
        if (!status.isEmpty()) {
            graphics.text(font, font.plainSubstrByWidth(label("status." + status).getString(), width - 32),
                16, height - 40, AdminTheme.ALMOND, false);
        }
    }
}
