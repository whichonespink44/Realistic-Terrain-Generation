package com.whichonespink.rtg.surface.rule;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared repeating beds and gentle-ground materials for the three Badlands variants.
 */
public record BadlandsStrata(List<Layer> layers, String top, String filler) {

    public static final Gson JSON = new Gson();
    public static final Codec<BadlandsStrata> CODEC = Codec.PASSTHROUGH.xmap(BadlandsStrata::decode, BadlandsStrata::encode);

    public BadlandsStrata {

        layers = layers == null ? defaultLayers() : List.copyOf(layers);
        if (layers.isEmpty() || layers.size() > 64) {
            throw new IllegalArgumentException("Badlands strata need between 1 and 64 layers");
        }

        top = top == null ? "minecraft:red_sand" : top;
        filler = filler == null ? "minecraft:red_sandstone" : filler;
        Identifier.parse(top);
        Identifier.parse(filler);
    }

    public static BadlandsStrata defaults() {

        return new BadlandsStrata(null, null, null);
    }

    private static BadlandsStrata decode(Dynamic<?> value) {

        return JSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), BadlandsStrata.class);
    }

    private static Dynamic<?> encode(BadlandsStrata value) {

        return new Dynamic<>(JsonOps.INSTANCE, JSON.toJsonTree(value));
    }

    private static List<Layer> defaultLayers() {

        String[] materials = {"terracotta", "orange_terracotta", "red_terracotta", "white_terracotta",
            "light_gray_terracotta", "terracotta", "orange_terracotta", "yellow_terracotta", "brown_terracotta",
            "terracotta", "red_terracotta", "orange_terracotta", "light_gray_terracotta", "white_terracotta",
            "orange_terracotta", "terracotta", "brown_terracotta"};
        int[] widths = {7, 5, 3, 2, 1, 6, 4, 2, 2, 8, 2, 5, 1, 2, 6, 4, 2};
        var result = new ArrayList<Layer>();
        for (int index = 0; index < widths.length; index++) {
            result.add(new Layer("minecraft:" + materials[index], widths[index]));
        }

        return List.copyOf(result);
    }

    public Resolved resolve() {

        int size = 0;
        for (var layer : layers) {
            size += layer.thickness();
        }

        var beds = new BlockState[size];
        int index = 0;
        for (var layer : layers) {
            var state = material(layer.block(), true);
            for (int count = 0; count < layer.thickness(); count++) {
                beds[index++] = state;
            }
        }

        return new Resolved(beds, material(top, false), material(filler, true));
    }

    private static BlockState material(String name, boolean stable) {

        var id = Identifier.parse(name);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            throw new IllegalArgumentException("Unknown Badlands material: " + name);
        }

        var state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()
            || !state.isSolidRender() || stable && state.getBlock() instanceof FallingBlock) {
            throw new IllegalArgumentException("Badlands beds and filler must be stable solid blocks: " + name);
        }

        return state;
    }

    public record Layer(String block, int thickness) {

        public Layer {

            if (block == null || block.isBlank() || thickness < 1 || thickness > 32) {
                throw new IllegalArgumentException("Badlands layer requires a block and thickness from 1 to 32");
            }

            Identifier.parse(block);
        }
    }

    public record Resolved(BlockState[] beds, BlockState top, BlockState filler) {

    }
}
