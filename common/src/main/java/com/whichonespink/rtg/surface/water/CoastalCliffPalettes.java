package com.whichonespink.rtg.surface.water;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stores ordered coastal rock beds without changing style distribution.
 * Missing families use their established defaults. Block states are resolved when a surface application
 * first needs them, keeping registry lookups out of the per-block material selection.
 */
public record CoastalCliffPalettes(Palette pale, Palette dark, Palette warm, Palette frozen) {

    public static final Gson JSON = new Gson();
    public static final Codec<CoastalCliffPalettes> CODEC = Codec.PASSTHROUGH.xmap(
        CoastalCliffPalettes::decode, CoastalCliffPalettes::encode);

    private static CoastalCliffPalettes decode(Dynamic<?> value) {

        return JSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), CoastalCliffPalettes.class);
    }

    private static Dynamic<?> encode(CoastalCliffPalettes value) {

        return new Dynamic<>(JsonOps.INSTANCE, JSON.toJsonTree(value));
    }

    public CoastalCliffPalettes {

        if (pale == null) {
            pale = new Palette(List.of(new Layer("minecraft:calcite", 12),
                new Layer("minecraft:diorite", 1), new Layer("minecraft:white_concrete_powder", 5)));
        }

        if (dark == null) {
            dark = new Palette(List.of(new Layer("minecraft:tuff", 3), new Layer("minecraft:andesite", 4),
                new Layer("minecraft:stone", 11)));
        }

        if (warm == null) {
            warm = new Palette(
                List.of(new Layer("minecraft:brown_concrete_powder", 1), new Layer("minecraft:packed_mud", 5),
                    new Layer("minecraft:dripstone_block", 12)));
        }

        if (frozen == null) {
            frozen = new Palette(List.of(new Layer("minecraft:packed_ice", 1), new Layer("minecraft:packed_ice", 5),
                new Layer("minecraft:packed_ice", 12)));
        }
    }

    public static CoastalCliffPalettes defaults() {

        return new CoastalCliffPalettes(null, null, null, null);
    }

    public Palette palette(CoastalCliffStyle.Family family) {

        return switch (family) {
            case PALE -> pale;
            case DARK -> dark;
            case WARM -> warm;
            case FROZEN -> frozen;
        };
    }

    public CoastalCliffPalettes with(CoastalCliffStyle.Family family, Palette value) {

        return switch (family) {
            case PALE -> new CoastalCliffPalettes(value, dark, warm, frozen);
            case DARK -> new CoastalCliffPalettes(pale, value, warm, frozen);
            case WARM -> new CoastalCliffPalettes(pale, dark, value, frozen);
            case FROZEN -> new CoastalCliffPalettes(pale, dark, warm, value);
        };
    }

    public BlockState[][] resolve() {

        var families = CoastalCliffStyle.Family.values();
        var result = new BlockState[families.length][];
        for (var family : families) {
            result[family.ordinal()] = palette(family).resolve();
        }

        return result;
    }

    public record Layer(String block, int thickness) {

        public Layer {

            Identifier.parse(block);
            if (thickness < 1 || thickness > 32) {
                throw new IllegalArgumentException("Cliff layer thickness must be between 1 and 32");
            }
        }
    }

    public record Palette(List<Layer> layers) {

        public Palette {

            layers = List.copyOf(layers);
            if (layers.isEmpty() || layers.size() > 8) {
                throw new IllegalArgumentException("Cliff palettes need between 1 and 8 layers");
            }
        }

        public Palette with(int index, Layer layer) {

            var updated = new ArrayList<>(layers);
            updated.set(index, layer);
            return new Palette(updated);
        }

        private BlockState[] resolve() {

            int size = 0;
            for (var layer : layers) {
                size += layer.thickness();
            }

            var result = new BlockState[size];
            int index = 0;
            for (var layer : layers) {
                var id = Identifier.parse(layer.block());
                var material = Blocks.STONE.defaultBlockState();
                if (BuiltInRegistries.BLOCK.containsKey(id)) {
                    material = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
                }

                for (int i = 0; i < layer.thickness(); i++) {
                    result[index++] = material;
                }
            }

            return result;
        }
    }
}
