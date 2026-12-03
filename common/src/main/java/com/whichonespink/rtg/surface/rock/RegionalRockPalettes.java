package com.whichonespink.rtg.surface.rock;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Optional regional replacements for rock roles; soil and snow cover keep their authored materials.
 */
public record RegionalRockPalettes(boolean enabled, List<String> dark) {

    public enum Family {

        NORMAL, DARK
    }

    public RegionalRockPalettes {

        dark = validate(dark == null ? List.of("minecraft:blackstone", "minecraft:basalt",
            "minecraft:gravel", "minecraft:cobbled_deepslate", "minecraft:tuff", "minecraft:deepslate",
            "minecraft:andesite", "minecraft:blackstone") : dark);
    }

    private static List<String> validate(List<String> blocks) {

        if (blocks.size() != 8) {
            throw new IllegalArgumentException("Regional rock palettes need eight rock materials");
        }

        for (String block : blocks) {
            Identifier.parse(block);
        }

        return List.copyOf(blocks);
    }

    public static RegionalRockPalettes defaults() {

        return new RegionalRockPalettes(false, null);
    }

    public RegionalRockPalettes enabled(boolean value) {

        return new RegionalRockPalettes(value, dark);
    }

    public List<String> palette(Family family) {

        if (family == Family.NORMAL) {
            throw new IllegalArgumentException("Normal rock uses the shading treatment's existing materials");
        }

        return dark;
    }

    public RegionalRockPalettes material(Family family, int slot, String block) {

        var changed = new ArrayList<>(palette(family));
        changed.set(slot, block);
        return new RegionalRockPalettes(enabled, changed);
    }

    public static Family family(double selection, double patch) {

        double value = selection + Math.clamp(patch * 2, -1, 1) * .02;
        if (value <= -.15) {
            return Family.DARK;
        }

        return Family.NORMAL;
    }

    public static boolean transition(double selection) {

        return Math.abs(selection + .15) < .02;
    }

    public BlockState[][] resolve(BlockState[] normal) {

        var result = new BlockState[Family.values().length][];
        result[Family.NORMAL.ordinal()] = normal;
        for (Family family : new Family[]{Family.DARK}) {
            var states = normal.clone();
            var blocks = palette(family);
            for (int slot = 0; slot < blocks.size(); slot++) {
                var id = Identifier.parse(blocks.get(slot));
                if (BuiltInRegistries.BLOCK.containsKey(id)) {
                    states[slot] = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
                }
            }

            result[family.ordinal()] = states;
        }

        return result;
    }
}
