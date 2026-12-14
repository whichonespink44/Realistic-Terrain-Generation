package com.whichonespink.rtg;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTestHelper;

import com.whichonespink.rtg.surface.rock.RockSurfaceRule;
import com.whichonespink.rtg.surface.rock.RockSurfaceRules;
import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.terrain.SurfaceGraphBaseline;

/**
 * Checks rock-surface rules and material selection against fixed reference digests.
 *
 * <p>Called by the generation settings checks to detect changes that a successful settings round trip wouldn't
 * catch, such as a different rule order or selected material.
 */
final class RockSurfaceRegressionTest {

    private RockSurfaceRegressionTest() {

    }

    static void check(GameTestHelper test) throws Exception {

        var rules = MessageDigest.getInstance("SHA-256");
        var materials = MessageDigest.getInstance("SHA-256");
        var original = JsonParser.parseString("{\"type\":\"minecraft:block\","
            + "\"result_state\":{\"Name\":\"minecraft:stone\"}}");
        var cases = new ArrayList<RockSurfaceSettings>();
        var defaults = RockSurfaceSettings.defaults();
        for (double mode : new double[]{0, .49, .5, 1, 1.49, 1.5, 2, 2.49, 2.5, 3, 3.49, 3.5, 4, 4.5, 5, 5.5, 6}) {
            cases.add(defaults.with(14, mode));
        }

        for (int index = 0; index < RockSurfaceSettings.COUNT; index++) {
            for (double value : new double[]{RockSurfaceSettings.min(index), RockSurfaceSettings.max(index),
                (RockSurfaceSettings.min(index) + RockSurfaceSettings.max(index)) * .5}) {
                var values = new ArrayList<>(defaults.values());
                values.set(index, value);
                cases.add(new RockSurfaceSettings(true, values));
            }
        }

        cases.add(defaults.enabled(false));
        cases.add(defaults.ground(List.of()));
        cases.add(defaults.ground(List.of("minecraft:dirt")));
        cases.add(defaults.material(0, "missing:rock"));
        cases.add(defaults.with(14, 3).material(8, "minecraft:snow_block"));
        for (var settings : cases) {
            var global = RockSurfaceRules.apply(original, settings);
            var custom = RockSurfaceRules.apply(original, defaults,
                Map.of("minecraft:plains", settings, "minecraft:stony_peaks", defaults.enabled(false)));
            SurfaceGraphBaseline.restoreRockSelectors(global);
            SurfaceGraphBaseline.restoreRockSelectors(custom);
            update(rules, global.toString());
            update(rules, custom.toString());
            for (var entry : RockSurfaceRules.noises(settings,
                Map.of("minecraft:plains", settings)).entrySet()) {
                update(rules, entry.getKey());
                update(rules, entry.getValue().toString());
            }

            for (double angle : new double[]{0, 15, 22, 45, 55, 73, 89}) {
                for (double variation : new double[]{-1, 0, 1}) {
                    for (double selection : new double[]{-1, -.25, 0, .25, 1}) {
                        for (double background : new double[]{-1, 0, 1}) {
                            int slot = RockSurfaceRule.slopeMaterial(settings, angle, variation, selection, background);
                            materials.update((byte) slot);
                            materials.update((byte) RockSurfaceRule.backgroundMaterial(settings, slot, selection));
                        }
                    }
                }
            }

            for (int slot = 0; slot < 10; slot++) {
                for (double patch : new double[]{-1, -.2, 0, .2, 1}) {
                    materials.update((byte) RockSurfaceRule.backgroundMaterial(settings, slot, patch));
                }
            }
        }

        test.assertTrue(HexFormat.of().formatHex(rules.digest()).equals(
            "8892acdae7cb7f27e498d8b52d6668a0c151820faf5fc597382b1f3d6a72a5ed"), "Rock rule and noise definitions unchanged");
        test.assertTrue(HexFormat.of().formatHex(materials.digest()).equals(
            "c181ce5674e36c466dba9fec1f8b7ce9b196dbd6feacb04533c35da0fdebb434"), "Rock material selections unchanged");
    }

    private static void update(MessageDigest digest, String value) {

        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }
}
