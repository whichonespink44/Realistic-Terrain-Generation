package com.whichonespink.rtg.workbench.map;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionVariant;

public final class RegionalMapOverlayTest {

    public static void run() {

        checkLegend();
        var identities = new ArrayList<RegionVariant>();
        for (int i = 0; i < 10; i++) {
            identities.add(new RegionVariant("rtg:v" + i, "Style " + i, i + 1));
        }

        var settings = new RegionalSettings(.5, .4,
            Map.of("minecraft:forest", new RegionalSettings.Override(2.0, null)));
        var recipe = List.copyOf(identities);
        var overlay = new RegionalMapOverlay(42, "minecraft:forest", recipe, settings, 1.5);
        check(overlay.matches("forest") && overlay.matches("minecraft:forest") && !overlay.matches("birch_forest"),
            "Map aliases select the canonical generation biome only");
        var alias = new RegionalMapOverlay(42, "forest", recipe, settings, 1.5);
        check(alias.sample(100, 200).equals(overlay.sample(100, 200)), "Alias uses the same region seed and overrides");
        var runtime = new BiomeRegions(42, "minecraft:forest", settings.geometry("minecraft:forest", 1.5),
            identities);
        var colours = new HashSet<Integer>();
        for (var variant : identities) {
            colours.add(overlay.colour(variant.id()));
        }

        check(colours.size() == 10, "Ten variants have distinct legend colours");
        int mixed = 0;
        for (int x = -5000; x <= 5000; x += 137) {
            for (int z = -5000; z <= 5000; z += 173) {
                var sample = runtime.sample(x, z);
                check(sample.equals(overlay.sample(x, z)), "Overlay uses generation weights and settings");
                if (sample.weights().size() > 1) {
                    mixed++;
                    int colour = overlay.colour(x, z);
                    for (int shift : new int[]{0, 8, 16}) {
                        int minimum = 255, maximum = 0;
                        for (String id : sample.weights().keySet()) {
                            int channel = (overlay.colour(id) >> shift) & 255;
                            minimum = Math.min(minimum, channel);
                            maximum = Math.max(maximum, channel);
                        }

                        int channel = (colour >> shift) & 255;
                        check(channel >= minimum - 1 && channel <= maximum,
                            "Mixed colours remain between their contributing colours without dark stripes");
                    }
                }
                else {
                    check(overlay.colour(x, z) == overlay.colour(sample.weights().keySet().iterator().next()),
                        "Pure samples use their legend colour");
                }
            }
        }

        check(mixed > 0, "Fixture includes mixed areas");
        var snapshot = overlay.sample(100, 200);
        var edited = List.of(new RegionVariant("rtg:replacement", "Replacement", 1));
        new RegionalMapOverlay(42, "minecraft:forest", edited, settings, 1.5);
        check(overlay.sample(100, 200).equals(snapshot), "Separate drafts cannot mutate an existing overlay");
    }

    private static void checkLegend() {

        var compact = RegionLegendLayout.fit(84, 175);
        check(compact.compact() && compact.rows() == 2 && compact.pages(2) == 1,
            "Both Forest entries fit above the compact map footer");
        check(compact.pages(5) == 3, "Partial last page remains reachable");
        var wide = RegionLegendLayout.fit(84, 415);
        check(!wide.compact() && wide.heading(), "Roomy maps keep the help and IDs");
        for (int space = 60; space <= 700; space++) {
            var layout = RegionLegendLayout.fit(84, 84 + space);
            check(layout.rows() > 0 && layout.firstY() + layout.rows() * layout.pitch() <= 84 + space,
                "Variant legend fits above footer at height " + space);
        }
    }

    private static void check(boolean value, String message) {

        if (!value) {
            throw new AssertionError(message);
        }
    }
}
