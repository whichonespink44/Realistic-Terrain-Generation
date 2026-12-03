package com.whichonespink.rtg.decoration.brush.helper;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Builds vanilla material lists and palette entries for patch defaults.
 *
 * <p>vanilla expands space-separated block names into minecraft identifiers, retaining only registered
 * blocks in their supplied order. variant creates a weighted minecraft entry without checking registry
 * membership. Neither helper decides whether a block can survive at a placement position.
 */
public final class PatchMaterials {

    public static List<String> vanilla(String names) {

        return Arrays.stream(names.split(" ")).filter(s -> !s.isEmpty()).map(s -> "minecraft:" + s)
            .filter(s -> BuiltInRegistries.BLOCK.containsKey(Identifier.parse(s))).toList();
    }

    public static WeightedBlock variant(String id, int weight) {

        return new WeightedBlock("minecraft:" + id, weight);
    }
}
