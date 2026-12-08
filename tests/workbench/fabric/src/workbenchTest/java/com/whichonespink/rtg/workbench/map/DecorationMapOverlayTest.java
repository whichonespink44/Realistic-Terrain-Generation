package com.whichonespink.rtg.workbench.map;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.whichonespink.rtg.config.DecorationRegionSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.region.DecorationRegions;
import com.whichonespink.rtg.decoration.region.RegionVariant;

public final class DecorationMapOverlayTest {

    public static void run() {

        var variants = new ArrayList<DecorationVariant>();
        var identities = new ArrayList<RegionVariant>();
        for (int i = 0; i < 10; i++) {
            variants.add(new DecorationVariant("rtg:v" + i, "Style " + i, i + 1, List.of()));
            identities.add(variants.getLast().region());
        }

        var settings = new DecorationRegionSettings(.5, .4,
            Map.of("minecraft:forest", new DecorationRegionSettings.Override(2.0, null)));
        var recipe = BiomeRecipe.empty().variants(variants);
        var overlay = new DecorationMapOverlay(42, "minecraft:forest", recipe, settings, 1.5);
        check(overlay.matches("forest") && overlay.matches("minecraft:forest") && !overlay.matches("birch_forest"),
            "Map aliases select the canonical generation biome only");
        var alias = new DecorationMapOverlay(42, "forest", recipe, settings, 1.5);
        check(alias.sample(100, 200).equals(overlay.sample(100, 200)), "Alias uses the same region seed and overrides");
        var runtime = new DecorationRegions(42, "minecraft:forest", settings.geometry("minecraft:forest", 1.5),
            identities);
        var colours = new HashSet<Integer>();
        for (var variant : variants) {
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
        var edited = recipe.variants(List.of(new DecorationVariant("rtg:replacement", "Replacement", 1, List.of())));
        new DecorationMapOverlay(42, "minecraft:forest", edited, settings, 1.5);
        check(overlay.sample(100, 200).equals(snapshot), "Separate drafts cannot mutate an existing overlay");
    }

    private static void check(boolean value, String message) {

        if (!value) {
            throw new AssertionError(message);
        }
    }
}
