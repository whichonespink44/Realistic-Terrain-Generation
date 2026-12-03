package com.whichonespink.rtg.surface.water;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Material roles for the existing ocean sediment patterns.
 */
public record OceanFloorMaterials(Palette warm, Palette lukewarm, Palette temperate, Palette cold) {

    public static final Gson JSON = new Gson();

    public OceanFloorMaterials {

        warm = warm == null ? Palette.defaults() : warm;
        lukewarm = lukewarm == null ? Palette.defaults() : lukewarm;
        temperate = temperate == null ? Palette.defaults() : temperate;
        cold = cold == null ? Palette.defaults() : cold;
    }

    public static OceanFloorMaterials defaults() {

        return new OceanFloorMaterials(null, null, null, null);
    }

    public Palette palette(String family) {

        return switch (family) {
            case "warm" -> warm;
            case "lukewarm" -> lukewarm;
            case "temperate" -> temperate;
            case "cold" -> cold;
            default -> throw new IllegalArgumentException("Unknown ocean family: " + family);
        };
    }

    public void validate() {

        warm.resolve();
        lukewarm.resolve();
        temperate.resolve();
        cold.resolve();
    }

    public record Palette(Material sand, Material gravel, Material clay) {

        public static final Codec<Palette> CODEC = Codec.PASSTHROUGH.xmap(Palette::decode, Palette::encode);

        public Palette {

            sand = sand == null ? new Material("minecraft:sand", "minecraft:sandstone", "minecraft:sandstone") : sand;
            gravel = gravel == null ? new Material("minecraft:gravel", "minecraft:gravel", "minecraft:stone") : gravel;
            clay = clay == null ? new Material("minecraft:clay", "minecraft:clay", "minecraft:stone") : clay;
        }

        public static Palette defaults() {

            return new Palette(null, null, null);
        }

        private static Palette decode(Dynamic<?> value) {

            return JSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), Palette.class);
        }

        private static Dynamic<?> encode(Palette value) {

            return new Dynamic<>(JsonOps.INSTANCE, JSON.toJsonTree(value));
        }

        public BlockState[][] resolve() {

            return new BlockState[][]{sand.resolve(), gravel.resolve(), clay.resolve()};
        }
    }

    public record Material(String top, String filler, String support) {

        public Material {

            if (top == null || top.isBlank()) {
                throw new IllegalArgumentException("Ocean material requires a top block");
            }

            filler = filler == null ? top : filler;
            if (support == null) {
                support = "minecraft:stone";
            }

            Identifier.parse(top);
            Identifier.parse(filler);
            Identifier.parse(support);
        }

        private BlockState[] resolve() {

            var upper = block(top);
            var lower = block(filler);
            var safe = block(support);
            if (safe.getBlock() instanceof FallingBlock || !safe.isSolidRender()) {
                throw new IllegalArgumentException("Ocean support must be a solid, non-falling block: " + support);
            }

            return new BlockState[]{upper, lower, safe};
        }

        private static BlockState block(String name) {

            var id = Identifier.parse(name);
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                throw new IllegalArgumentException("Unknown ocean material: " + name);
            }

            var state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
            if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                throw new IllegalArgumentException("Ocean material must be a dry block without a block entity: " + name);
            }

            return state;
        }
    }
}
