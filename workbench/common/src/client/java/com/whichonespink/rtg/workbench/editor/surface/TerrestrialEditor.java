package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.surface.InitialSnow;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.workbench.editor.CopySelection;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceBook.Rule;
import com.whichonespink.rtg.surface.TerrestrialSurface;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Options;
import com.whichonespink.rtg.surface.TerrestrialSurface.Rock;
import com.whichonespink.rtg.surface.TerrestrialSurface.Snow;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;
import com.whichonespink.rtg.surface.TerrestrialSurface.Underwater;

final class TerrestrialEditor {

    private enum Page {MAIN, COPY, ROCK, DARK, FILLER, ELIGIBLE, SNOW_BLOCKS}

    private final SurfaceTarget target;
    private final VariantSurfaceEditor variants;
    private final SurfaceEditorView view;
    private final Supplier<Rule> rule;
    private final Consumer<Rule> replace;
    private final SnowCoverEditor snow;
    private Page page = Page.MAIN;
    private SurfaceCopy section;
    private SourceChoice source;
    private boolean customised;
    private CopySelection selection;
    private String search = "";
    private String normalRock;

    TerrestrialEditor(SurfaceTarget target, VariantSurfaceEditor variants, SurfaceEditorView view, Supplier<Rule> rule,
                      Consumer<Rule> replace) {

        this.target = target;
        this.variants = variants;
        this.view = view;
        this.rule = rule;
        this.replace = replace;
        snow = new SnowCoverEditor(variants, view, this::snow, this::saveSnow);
    }

    void reset() {

        page = Page.MAIN;
        search = "";
        source = null;
        normalRock = null;
        section = null;
        snow.reset();
    }

    String route() {

        return page + "/" + section + "/" + (source == null ? "" : source.label());
    }

    private String key() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    private SurfaceBook book() {

        return target.book();
    }

    TerrestrialSurface current() {

        return book().features(key()).treatment();
    }

    private void save(SurfaceBook book) {

        target.save(book);
    }

    private void save(TerrestrialSurface value) {

        save(book().features(key(), book().features(key()).treatment(value)));
    }

    private Snow snow() {

        return current().snow();
    }

    private void saveSnow(Snow value) {

        save(current().snow(value));
    }

    void header() {

        var t = current();
        String mode = switch (t.mode()) {
            case INHERIT -> "Inherit";
            case EXTEND -> "Extend";
            case REPLACE -> "Replace";
        };
        if (!view.group("Terrestrial surface", mode)) {
            return;
        }

        variants.scalar("features.treatment.mode");
        switch (t.mode()) {
            case INHERIT -> {
                view.row("Mode: Inherit (cycle)", this::extend);
                view.note("Use the supplied surface unchanged. Stored terrestrial settings are inactive.");
            }
            case EXTEND -> {
                view.row("Mode: Extend (cycle)", this::replaceSurface);
                view.note(
                    "Keep inherited layers. Surface mixes run before decorations. Rock mixes only affect base stone.");
                view.note("Fixed bases, slope cover, strata and snow cover are inactive in Extend.");
            }
            case REPLACE -> {
                view.row("Mode: Replace (cycle)", this::inherit);
                view.note("Inherited top and filler come from the native surface. First matching mix wins.");
                String fallback = book().base(key()).requiresMix() ? "Expose rock or strata" : "Use base surface";
                variants.scalar("base.mixesOnly");
                view.row("Between mixes: " + fallback, this::toggleMixesOnly);
                underwater(t.shallows());
                var f = book().features(key());
                view.note("Slope cover " + state(f.cover().enabled()) + ", rock " + state(t.rock().enabled())
                    + ", strata " + state(f.strata().enabled()) + ", snow " + state(t.snow().line().enabled()));
            }
        }

        view.row("Copy surface or section...", this::copy);
    }

    private void underwater(Underwater water) {

        variants.scalar("features.treatment.underwater.reach");
        view.number("Underwater reach", water.reach(), 0, Underwater.MAX_REACH,
            "Maximum water depth in blocks above the bed. Zero keeps the surface on dry land.",
            this::reach, TerrestrialEditor::integer, this::resetReach);
        if (water.reach() == 0) {
            return;
        }

        variants.scalar("features.treatment.underwater.mixes");
        view.row("Include surface mixes: " + state(water.mixes()), this::wetMixes);
        variants.scalar("features.treatment.underwater.filler");
        view.row("Include filler: " + state(water.filler()), this::wetFiller);
        String first = water.terrestrialFirst() ? "Terrestrial surface" : "Water treatment";
        variants.scalar("features.treatment.underwater.terrestrialFirst");
        view.row("Inland bed priority: " + first, this::wetPriority);
        view.note("Explicit inland bed policies take priority. Ocean floors keep their own treatment.");
    }

    private void reach(double value) {

        var water = current().shallows();
        int blocks = (int) Math.round(value);
        save(current().underwater(new Underwater(blocks, water.mixes(), water.filler(), water.terrestrialFirst())));
        if ((blocks == 0) != (water.reach() == 0)) {
            view.rebuildEditor();
        }
    }

    private void resetReach() {

        reach(0);
    }

    private void wetMixes() {

        var w = current().shallows();
        save(current().underwater(new Underwater(w.reach(), !w.mixes(), w.filler(), w.terrestrialFirst())));
        view.rebuildEditor();
    }

    private void wetFiller() {

        var w = current().shallows();
        save(current().underwater(new Underwater(w.reach(), w.mixes(), !w.filler(), w.terrestrialFirst())));
        view.rebuildEditor();
    }

    private void wetPriority() {

        var w = current().shallows();
        save(current().underwater(new Underwater(w.reach(), w.mixes(), w.filler(), !w.terrestrialFirst())));
        view.rebuildEditor();
    }

    private void toggleMixesOnly() {

        save(book().base(key(), book().base(key()).toggleMixesOnly()));
        view.rebuildEditor();
    }

    private static String state(boolean enabled) {

        return enabled ? "ON" : "OFF";
    }

    private void inherit() {

        mode(Mode.INHERIT);
    }

    private void extend() {

        mode(Mode.EXTEND);
    }

    private void replaceSurface() {

        mode(Mode.REPLACE);
    }

    private void mode(Mode mode) {

        save(current().mode(mode));
        view.rebuildEditor();
    }

    void snowControls() {

        snow.build();
    }

    boolean rockControls() {

        var t = current();
        var r = t.rock();
        if (!view.group("Rock shading", state(r.enabled()))) {
            return r.enabled();
        }

        variants.scalar("features.treatment.rock.enabled");
        view.row("Rock shading: " + state(r.enabled()), this::toggleRock);
        if (!r.enabled()) {
            return false;
        }

        if (t.mode() == Mode.REPLACE) {
            variants.scalar("features.treatment.rock.base");
            view.row("Base rock: " + (r.base().isEmpty() ? "Inherit underlying rock" : r.base()), this::chooseRock);
            if (book().features(key()).strata().enabled()) {
                variants.scalar("features.treatment.rockFirst");
                view.row("Priority: " + (t.rockFirst() ? "Rock shading" : "Strata"), this::priority);
            }
        }

        if (variants.editable("features.treatment.rock.dark", "dark palette")) {
            view.row("Dark regional palette", this::openPalette);
        }

        variants.scalar("features.treatment.rock.depth");
        view.number("Rock depth", r.depth(), 1, 64, "Maximum depth from ground level, including the top.",
            this::rockDepth, TerrestrialEditor::integer, this::defaultRockDepth);
        return true;
    }

    private void openPalette() {

        open(Page.DARK);
    }

    private void palette() {

        var rock = current().rock();
        var blocks = new TreeSet<String>();
        if (!rock.base().isEmpty() && current().mode() == Mode.REPLACE) {
            blocks.add(rock.base());
        }

        for (var mix : rock.mixes()) {
            blocks.add(mix.block());
            if (mix.palette() != null) {
                for (var entry : mix.palette().alternatives()) {
                    blocks.add(entry.block());
                }
            }
        }

        if (rock.dark() != null) {
            blocks.addAll(rock.dark().keySet());
        }

        view.note("Choose alternatives for dark regions. Inherit keeps the normal material.");
        if (blocks.isEmpty()) {
            view.note("Set a base rock or add a rock mix first.");
        }

        for (String id : blocks) {
            String target = rock.dark() == null ? "Inherit" : rock.dark().getOrDefault(id, "Inherit");
            view.row(id + " to " + target, new Choice(id));
        }
    }

    private void toggleRock() {

        var r = current().rock();
        save(current().rock(new Rock(!r.enabled(), r.base(), r.depth(), r.mixes(), r.dark())));
        view.rebuildEditor();
    }

    private void priority() {

        var t = current();
        save(new TerrestrialSurface(t.mode(), t.rock(), t.snow(), !t.rockFirst(), t.underwater()));
        view.rebuildEditor();
    }

    private static String integer(double value) {

        return Long.toString(Math.round(value));
    }

    private void rockDepth(double value) {

        var r = current().rock();
        save(current().rock(new Rock(r.enabled(), r.base(), (int) Math.round(value), r.mixes(), r.dark())));
    }

    private void defaultRockDepth() {

        rockDepth(Rock.defaults().depth());
    }

    List<Rule> rocks(String biome) {

        return book().features(biome).treatment().rock().mixes();
    }

    void rocks(List<Rule> rules) {

        save(current().rock(current().rock().mixes(rules)));
    }

    Rule create(boolean rock) {

        var mix = Rule.forest();
        if (rock) {
            mix = mix.block("minecraft:andesite");
        }

        var target = current().mode() == Mode.EXTEND ? Target.SELECTED : Target.BASE;
        return mix.ground(List.of()).options(Options.defaults(target));
    }

    private Options options() {

        var options = rule.get().options();
        return options == null ? Options.defaults(Target.SELECTED) : options;
    }

    private void options(Options options) {

        replace.accept(rule.get().options(options));
    }

    void mixOptions(boolean rock) {

        var o = options();
        String target = switch (o.target()) {
            case BASE -> rock ? "Base rock" : "Biome top block";
            case SELECTED -> "Selected blocks";
            case ANY -> "Any eligible surface";
        };
        view.row("Target: " + target, this::cycleTarget);
        if (rock) {
            return;
        }

        if (current().mode() == Mode.EXTEND && o.target() == Target.BASE) {
            String top = book().base(key()).top();
            view.note(top.isEmpty() ? "No configured top block. This target matches nothing." : "Matches " + top);
        }

        view.heading("Mix filler");
        view.row("Filler: " + (o.filler().isEmpty() ? "Inherit" : o.filler()), this::chooseFiller);
        if (o.depth() < 0) {
            view.row("Filler depth: Inherit", this::defaultDepth);
        }
        else {
            view.number("Filler depth", o.depth(), 0, 16, "Blocks below the top.", this::depth,
                TerrestrialEditor::integer, this::defaultDepth);
            view.row("Inherit filler depth", this::inheritDepth);
        }

        if (current().mode() == Mode.EXTEND && o.overridesFiller()) {
            view.row("Additional eligible filler blocks (" + o.eligibleFiller().size() + ")", this::chooseEligible);
            view.note("Only contiguous dirt and selected blocks can change. The first other material stops the fill.");
        }
    }

    private void cycleTarget() {

        var o = options();
        var next = switch (o.target()) {
            case BASE -> Target.SELECTED;
            case SELECTED -> Target.ANY;
            case ANY -> Target.BASE;
        };
        options(new Options(next, o.filler(), o.depth(), o.eligibleFiller()));
        view.rebuildEditor();
    }

    private void depth(double value) {

        var o = options();
        options(new Options(o.target(), o.filler(), (int) Math.round(value), o.eligibleFiller()));
    }

    private void defaultDepth() {

        depth(3);
        view.rebuildEditor();
    }

    private void inheritDepth() {

        depth(-1);
        view.rebuildEditor();
    }

    private void chooseRock() {

        open(Page.ROCK);
    }

    private void chooseFiller() {

        open(Page.FILLER);
    }

    private void chooseEligible() {

        open(Page.ELIGIBLE);
    }

    void initialSnowControls() {

        var snow = book().initialSnow(key());
        String label = switch (snow.mode()) {
            case VANILLA -> "Vanilla";
            case DISABLED -> "Disabled";
            case SNOW_BLOCKS_ONLY -> "Snow blocks only";
            case ALLOWED_BLOCKS -> "Allowed blocks";
            case EXCLUDED_BLOCKS -> "Excluded blocks";
        };
        if (!view.group("Initial snowfall", label)) {
            return;
        }

        variants.scalar("initialSnow.mode");
        view.row("Placement: " + label + " (cycle)", this::cycleInitialSnow);
        view.note(
            "Filters natural snow layers during generation. Weather, snow brushes and stepped snow are separate.");
        if (snow.mode() == InitialSnow.Mode.ALLOWED_BLOCKS || snow.mode() == InitialSnow.Mode.EXCLUDED_BLOCKS) {
            if (!variants.editable("initialSnow.blocks", "snow blocks")) {
                for (String id : snow.blocks()) {
                    view.note(id);
                }

                return;
            }

            view.row("Select ground blocks (" + snow.blocks().size() + ")", this::snowBlocks);
            if (snow.blocks().isEmpty()) {
                if (snow.mode() == InitialSnow.Mode.ALLOWED_BLOCKS) {
                    view.note("No blocks selected. No initial snow layers will form.");
                }
                else {
                    view.note("No blocks excluded. Vanilla snow placement applies.");
                }
            }

            for (String id : snow.blocks()) {
                view.row("Remove " + id, new SnowBlockChoice(id));
            }
        }
    }

    private void cycleInitialSnow() {

        var snow = book().initialSnow(key());
        var modes = InitialSnow.Mode.values();
        var next = modes[(snow.mode().ordinal() + 1) % modes.length];
        save(book().initialSnow(key(), new InitialSnow(next, snow.blocks())));
        view.rebuildEditor();
    }

    private void snowBlocks() {

        open(Page.SNOW_BLOCKS);
    }

    private final class SnowBlockChoice implements Runnable {

        private final String id;

        SnowBlockChoice(String id) {

            this.id = id;
        }

        @Override
        public void run() {

            var snow = book().initialSnow(key());
            var blocks = new LinkedHashSet<>(snow.blocks());
            if (!blocks.remove(id)) {
                blocks.add(id);
            }

            save(book().initialSnow(key(), new InitialSnow(snow.mode(), blocks)));
            view.rebuildEditor();
        }
    }

    private void copy() {

        open(Page.COPY);
    }

    private void close() {

        open(Page.MAIN);
    }

    private void open(Page next) {

        reset();
        page = next;
        view.rebuildEditor();
    }

    private void search(String value) {

        search = value;
    }

    boolean buildPage() {

        if (page == Page.MAIN) {
            return false;
        }

        view.row(page == Page.SNOW_BLOCKS ? "< Done" : "< Cancel", this::close);
        if (page == Page.COPY) {
            copyPage();
            return true;
        }

        if (page == Page.DARK && normalRock == null) {
            palette();
            return true;
        }

        if (page != Page.ELIGIBLE && page != Page.SNOW_BLOCKS) {
            view.row("Inherit", new Choice(""));
        }

        view.search(search, "Search name or mod:block_id", this::search);
        view.row("Search blocks", view::rebuildEditor);
        String query = search.strip().toLowerCase(Locale.ROOT);
        for (var id : new TreeSet<>(BuiltInRegistries.BLOCK.keySet())) {
            String name = BuiltInRegistries.BLOCK.getValue(id).getName().getString();
            if (id.toString().contains(query) || name.toLowerCase(Locale.ROOT).contains(query)) {
                if (page == Page.SNOW_BLOCKS) {
                    String mark = book().initialSnow(key()).blocks().contains(id.toString()) ? "[ON] " : "";
                    view.row(mark + name + " / " + id, new SnowBlockChoice(id.toString()));
                    continue;
                }

                var choice = new Choice(id.toString());
                if (page == Page.ELIGIBLE) {
                    String mark = options().eligibleFiller().contains(id.toString()) ? "[ON] " : "";
                    view.row(mark + name + " / " + id, choice);
                }
                else {
                    view.material(id, choice);
                }
            }
        }

        return true;
    }

    private final class Choice implements Runnable {

        private final String id;

        Choice(String id) {

            this.id = id;
        }

        @Override
        public void run() {

            if (page == Page.DARK) {
                if (normalRock == null) {
                    normalRock = id;
                }
                else {
                    save(current().rock(current().rock().alternate(normalRock, id)));
                    normalRock = null;
                    search = "";
                }

                view.rebuildEditor();
                return;
            }

            if (page == Page.ROCK) {
                var r = current().rock();
                save(current().rock(new Rock(r.enabled(), id, r.depth(), r.mixes(), r.dark())));
            }
            else {
                var o = options();
                if (page == Page.ELIGIBLE) {
                    var ids = new ArrayList<>(o.eligibleFiller());
                    if (!ids.remove(id) && ids.size() < 32) {
                        ids.add(id);
                    }

                    options(new Options(o.target(), o.filler(), o.depth(), ids));
                    view.rebuildEditor();
                    return;
                }

                options(new Options(o.target(), id, o.depth(), o.eligibleFiller()));
            }

            close();
        }
    }

    void copyMix(boolean rock) {

        reset();
        page = Page.COPY;
        section = rock ? SurfaceCopy.ROCK_MIXES : SurfaceCopy.MIXES;
        view.rebuildEditor();
    }

    private void copyPage() {

        String destination = target.regional() ? target.selected().name() : "Biome base";
        view.heading("Copy to " + key() + " / " + destination);
        if (source != null) {
            view.note(section.label + " from " + source.label());
            if (section == SurfaceCopy.ALL && source.settings() != null) {
                view.row(customised ? "Customised settings only" : "Include inherited settings", this::toggleScope);
                if (customised && (source.settings().paused() || source.settings().settings().values().stream().noneMatch(
                    SurfaceOverride.Choice::active))) {
                    view.note("No active custom settings. Include inherited settings to copy the whole surface.");
                    return;
                }
            }

            if (target.regional()) {
                view.note("Copied settings stop following the base. Any saved overrides for them will be replaced.");
                for (var choice : target.saved().settings().values()) {
                    if (!choice.active()) {
                        view.note(
                            "This variant has saved settings that are currently switched off. Check before replacing them.");
                        break;
                    }
                }

                if (section.collection()) {
                    view.note("The entire resulting list belongs to this variant, including any retained mixes.");
                }
            }

            view.note("Water policies, stepped snow and decorations stay unchanged.");
            if (selection != null) {
                var names = new ArrayList<String>();
                for (var rule : section.entries(source.value())) {
                    names.add(rule.block());
                }

                if (!selection.preview(names, section.entries(Treatment.from(book(), key())).size(), 32)) {
                    return;
                }
            }

            boolean append = selection != null && selection.append();
            view.row(append ? "Confirm append" : "Confirm replacement", this::confirm);
            return;
        }

        if (section == null) {
            for (var part : SurfaceCopy.values()) {
                if (current().mode() != Mode.INHERIT || part == SurfaceCopy.ALL || part == SurfaceCopy.INITIAL_SNOW) {
                    view.row(part.label, new SectionChoice(part, this));
                }
            }

            return;
        }

        view.search(search, "Search biomes and variants", this::search);
        var original = target.original();
        var keys = new TreeSet<>(original.features().keySet());
        keys.addAll(original.base().keySet());
        keys.addAll(original.biomes().keySet());
        keys.addAll(original.initialSnow().keySet());
        if (original.variants() != null) {
            keys.addAll(original.variants().keySet());
        }

        keys.addAll(target.regions().biomes().keySet());
        keys.add(key());
        for (String id : keys) {
            if (target.regional() || !key().equals(id)) {
                offer(id, id, null);
            }

            for (var variant : target.regions().variants(id)) {
                if (target.regional() && id.equals(key()) && variant.id().equals(target.selected().id())) {
                    continue;
                }

                var settings = original.variants(id).getOrDefault(variant.id(), SurfaceOverride.empty());
                offer(id, id + " / " + variant.name(), settings);
            }
        }
    }

    private void offer(String id, String label, SurfaceOverride settings) {

        String query = search.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (!label.toLowerCase(Locale.ROOT).replace(' ', '_').contains(query)) {
            return;
        }

        var choice = new SourceChoice(id, label, settings, this);
        if (!section.collection() || !section.entries(choice.value()).isEmpty()) {
            view.row(label, choice);
        }
    }

    private void toggleScope() {

        customised = !customised;
        view.rebuildEditor();
    }

    private record SectionChoice(SurfaceCopy value, TerrestrialEditor editor) implements Runnable {

        @Override
        public void run() {

            editor.section = value;
            editor.view.rebuildEditor();
        }
    }

    private record SourceChoice(String id, String label, SurfaceOverride settings, TerrestrialEditor editor)
        implements Runnable {

        Treatment value() {

            var base = Treatment.from(editor.target.original(), id);
            return settings == null ? base : settings.resolve(base);
        }

        @Override
        public void run() {

            editor.source = this;
            editor.customised = settings != null && editor.section == SurfaceCopy.ALL;
            editor.selection = null;
            if (editor.section.collection()) {
                var destination = Treatment.from(editor.book(), editor.key());
                editor.selection = new CopySelection(editor.view, editor.section.entries(value()).size(),
                    !editor.section.entries(destination).isEmpty());
            }

            editor.view.rebuildEditor();
        }
    }

    private void confirm() {

        var from = source.value();
        var to = Treatment.from(book(), key());
        List<Rule> selected = selection == null ? List.of() : selection.collect(section.entries(from));
        var custom = customised ? source.settings() : null;
        target.copy(section.changes(from, custom, to, selected, selection != null && selection.append()));
        close();
    }
}
