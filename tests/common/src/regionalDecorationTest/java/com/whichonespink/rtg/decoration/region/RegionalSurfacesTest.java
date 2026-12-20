package com.whichonespink.rtg.decoration.region;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.serialization.JsonOps;

import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.InitialSnow;
import com.whichonespink.rtg.surface.RegionalPainter;
import com.whichonespink.rtg.surface.RegionalSurfaces;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.surface.TerrestrialSurface;
import com.whichonespink.rtg.surface.biome.ShorePatchesTest;

final class RegionalSurfacesTest {

    private static final String BIOME = "minecraft:forest";
    private static final String A = "rtg:a";
    private static final String B = "rtg:b";
    private static final String C = "rtg:c";

    private RegionalSurfacesTest() {

    }

    static void verify() {

        ShorePatchesTest.verify();
        var regions = new RegionalBook(Map.of(BIOME, List.of(
            new RegionVariant(C, 0), new RegionVariant(B, 2), new RegionVariant(A, 1))));
        var rule = SurfaceBook.Rule.forest();
        var features = BiomeSurfaceSettings.defaults();
        var book = SurfaceBook.empty().base(BIOME, new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 3))
            .with(BIOME, List.of(rule))
            .features(BIOME, features.treatment(features.treatment().mode(TerrestrialSurface.Mode.REPLACE)))
            .initialSnow(BIOME, new InitialSnow(InitialSnow.Mode.EXCLUDED_BLOCKS, Set.of("minecraft:stone")));
        var base = Treatment.from(book, BIOME);
        var copied = SurfaceOverride.empty().active("base.top", true, base).active("mixes", true, base)
            .active("features.cover.threshold", true, base).active("features.strata", true, base)
            .active("features.treatment.rock.dark", true, base).active("features.treatment.underwater.reach", true,
                base);
        var saved = copied.with("base.depth", 5).active("base.depth", false, base);
        var draft = book.variant(BIOME, B, saved).variant(BIOME, C, saved.with("mixes", List.of()));
        var json = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, draft).getOrThrow();
        var loaded = SurfaceBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        var plan = RegionalSurfaces.compile(loaded, regions).plan(BIOME);
        check(!plan.needsSampling() && plan.variant(A) == plan.variant(B), "Equal overrides should share a group");
        check(!plan.indices().containsKey(C), "Zero weight participated");
        check(plan.variant(A).ground().equals(List.of(rule)), "Ground mixes lost");

        var changed = loaded.base(BIOME, new SurfaceBook.Base("minecraft:sand", "minecraft:gravel", 2))
            .with(BIOME, List.of());
        var reloaded = RegionalSurfaces.compile(changed, regions).plan(BIOME);
        check(reloaded.needsSampling() && reloaded.variant(A).ground().isEmpty(), "Base changes lost");
        check(reloaded.variant(B).ground().equals(List.of(rule)), "Copied mixes changed");
        var effective = reloaded.variant(B).treatment();
        check(effective.base().equals(new SurfaceBook.Base("minecraft:grass_block", "minecraft:gravel", 2)),
            "Inherited values did not follow the base");
        var restored = loaded.variants(BIOME).get(B).active("base.depth", true, effective);
        check(restored.resolve(effective).base().depth() == 5, "Dormant depth lost on reload");
        check(restored.clear("base.depth").resolve(effective).base().depth() == 2, "Clear did not inherit");
        check(saved.reset("base.depth", effective).active("base.depth", true, base).resolve(base).base().depth() == 2,
            "Reset did not replace the stored depth");
        check(loaded.variants(BIOME).get(C).resolve(base).mixes().isEmpty(), "Empty override lost");
        check(plan.variant(A).treatment().equals(base), "Reload modified an existing plan");

        var distinct = copied.with("mixes", List.of(rule.duplicate()));
        check(RegionalSurfaces.compile(book.variant(BIOME, B, distinct), regions).plan(BIOME).needsSampling(),
            "Different noise identities grouped");
        var snow = copied.with("features.treatment.snow.coverage", Math.nextDown(1.0));
        check(RegionalSurfaces.compile(book.variant(BIOME, B, snow), regions).plan(BIOME).needsSampling(),
            "Near-equal settings grouped");
        var custom = copied.with("features.treatment.underwater.reach", 4)
            .with("features.treatment.underwater.terrestrialFirst", true).with("initialSnow.blocks", List.of())
            .with("features.cover.threshold", 42).resolve(base);
        var water = custom.features().treatment().shallows();
        check(water.reach() == 4 && water.terrestrialFirst(), "Underwater settings lost");
        check(custom.initialSnow().blocks().isEmpty() && custom.features().cover().angular().threshold() == 42,
            "Initial exclusions or slope lost");
        selection(book);
        var orphan = RegionalSurfaces.compile(book.variant(BIOME, "rtg:missing", distinct), regions);
        check(orphan.warnings().size() == 1 && !orphan.plan(BIOME).needsSampling(), "Orphan participated");
        try {
            RegionalSurfaces.compile(book.variant(BIOME, C, copied.with("base.depth", 17)), regions);
            throw new AssertionError("Invalid zero-weight override accepted");
        }
        catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains(BIOME) && expected.getMessage().contains(C), "Missing diagnostic");
        }
    }

    private static void selection(SurfaceBook book) {

        var variants = List.of(new RegionVariant(A, 1), new RegionVariant(B, 1), new RegionVariant(C, 1),
            new RegionVariant("rtg:d", 1));
        var regions = new RegionalBook(Map.of(BIOME, variants));
        var settings = new RegionalSettings(.125, .4, Map.of());
        var custom = book.variant(BIOME, B, SurfaceOverride.empty().with("base.depth", 4))
            .variant(BIOME, C, SurfaceOverride.empty().with("base.depth", 5));
        var plans = RegionalSurfaces.compile(custom, regions);
        var indices = plans.plan(BIOME).indices();
        var scratch = new BiomeRegions.Scratch();
        long fingerprint = 0;
        int mixed = 0;
        int junctions = 0;
        for (long seed : new long[]{0, 17, -991}) {
            var painter = new RegionalPainter(seed, custom, regions, plans, settings, 1);
            var field = painter.field(BIOME);
            var reordered = new RegionalBook(Map.of(BIOME, variants.reversed()));
            var reversed = new RegionalPainter(seed, custom, reordered, RegionalSurfaces.compile(custom, reordered),
                settings, 1);
            for (int x = -512; x < 512; x += 7) {
                for (int z = -512; z < 512; z += 9) {
                    var sample = field.regions().sample(x, z);
                    int sole = field.regions().accumulate(x, z, indices, scratch);
                    double[] expected = {sample.weight(A) + sample.weight("rtg:d"), sample.weight(B), sample.weight(C)};
                    int group = painter.select(BIOME, x, z).treatment().base().depth() - 3;
                    fingerprint = 31 * fingerprint + group;
                    check(expected[group] > 0, "Absent treatment selected");
                    check(reversed.select(BIOME, x, z).equals(field.select(x, z)), "Order-dependent patch");
                    if (sole >= 0) {
                        check(sole == group && Math.abs(1 - expected[group]) < 1e-12, "Pure core changed");
                        continue;
                    }

                    mixed++;
                    if (expected[0] > 0 && expected[1] > 0 && expected[2] > 0) {
                        junctions++;
                    }

                    for (int i = 0; i < expected.length; i++) {
                        check(Math.abs(expected[i] - scratch.weight(i)) < 1e-12, "Region weights diverged");
                    }
                }
            }
        }

        check(fingerprint == -2436037844949817430L, "Regional patch selection changed");
        check(mixed > 1000 && junctions > 100, "Insufficient mixed samples");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
