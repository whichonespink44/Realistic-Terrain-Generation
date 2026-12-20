package com.whichonespink.rtg.workbench.editor.surface;

import java.util.TreeMap;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Projects a variant into the existing controls without writing its resolved values to the biome.
 */
final class SurfaceTarget {

    private final WorkbenchEditingSession session;
    private final SurfaceEditorView view;
    private SurfaceBook cached;
    private SurfaceBook projected;
    private String cachedBiome;
    private String cachedId;

    SurfaceTarget(WorkbenchEditingSession session, SurfaceEditorView view) {

        this.session = session;
        this.view = view;
    }

    private String biome() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    boolean regional() {

        return view.selectedBiome() != null && session.surfaceVariant(biome());
    }

    RegionVariant selected() {

        return session.selectedVariant(biome());
    }

    RegionalBook regions() {

        return session.draft().regions();
    }

    void copy(SurfaceOverride changes) {

        try {
            if (regional()) {
                var merged = new TreeMap<>(saved().settings());
                merged.putAll(changes.settings());
                apply(new SurfaceOverride(merged));
            }
            else {
                var value = changes.resolve(base());
                save(original().base(biome(), value.base()).with(biome(), value.mixes())
                    .features(biome(), value.features()).initialSnow(biome(), value.initialSnow()));
            }
        }
        catch (RuntimeException invalid) {
            session.error("These settings are incompatible with the destination. " + invalid.getMessage());
        }
    }

    SurfaceBook original() {

        return session.draft().surface().ground();
    }

    Treatment base() {

        return Treatment.from(original(), biome());
    }

    SurfaceOverride saved() {

        return original().variants(biome()).getOrDefault(selected().id(), SurfaceOverride.empty());
    }

    SurfaceBook book() {

        var book = original();
        if (!regional()) {
            return book;
        }

        String biome = biome();
        String id = selected().id();
        if (cached == book && biome.equals(cachedBiome) && id.equals(cachedId)) {
            return projected;
        }

        var settings = saved();
        projected = book;
        if (!settings.isEmpty() && !settings.paused()) {
            var value = settings.resolve(base());
            projected = book.base(biome, value.base()).with(biome, value.mixes())
                .features(biome, value.features()).initialSnow(biome, value.initialSnow());
        }

        cached = book;
        cachedBiome = biome;
        cachedId = id;
        return projected;
    }

    void save(SurfaceBook edited) {

        if (!regional()) {
            var base = Treatment.from(edited, biome());
            for (var entry : edited.variants(biome()).entrySet()) {
                try {
                    entry.getValue().resolve(base);
                }
                catch (RuntimeException exception) {
                    session.error("Base edit conflicts with " + entry.getKey() + ". Check its overrides.");
                    view.rebuildEditor();
                    return;
                }
            }

            write(edited);
            return;
        }

        // Unchanged controls must keep following future biome edits.
        var before = SurfaceOverride.values(Treatment.from(book(), biome()));
        var after = SurfaceOverride.values(Treatment.from(edited, biome()));
        var saved = saved();
        var choices = new TreeMap<>(saved.settings());
        for (var entry : after.entrySet()) {
            String field = entry.getKey();
            if (!entry.getValue().equals(before.get(field))) {
                choices.put(field, new SurfaceOverride.Choice(true, entry.getValue()));
            }
        }

        apply(new SurfaceOverride(choices));
    }

    void apply(SurfaceOverride settings) {

        settings.resolve(base());
        write(original().variant(biome(), selected().id(), settings));
    }

    private void write(SurfaceBook book) {

        var draft = session.draft();
        session.edit(draft.withSurface(draft.surface().ground(book)));
        session.error("");
    }
}
