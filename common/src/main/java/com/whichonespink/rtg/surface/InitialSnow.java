package com.whichonespink.rtg.surface;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Filters vanilla's initial snow layers independently of weather, brushes and stepped snow.
 */
public record InitialSnow(Mode mode, Set<String> blocks) {

    public static final InitialSnow VANILLA = new InitialSnow(Mode.VANILLA, Set.of());

    public enum Mode {
        VANILLA, DISABLED, SNOW_BLOCKS_ONLY, ALLOWED_BLOCKS, EXCLUDED_BLOCKS
    }

    public InitialSnow {

        Objects.requireNonNull(mode, "Initial snowfall mode");
        if (blocks == null || blocks.isEmpty()) {
            blocks = Set.of();
        }
        else {
            var ids = new LinkedHashSet<String>();
            for (String block : blocks) {
                if (block.isBlank()) {
                    throw new IllegalArgumentException("Missing initial snowfall block ID");
                }

                ids.add(Identifier.parse(block).toString());
            }

            blocks = Collections.unmodifiableSet(ids);
        }
    }

    public boolean allowsLayer(BlockState ground) {

        return switch (mode) {
            case VANILLA -> true;
            case DISABLED -> false;
            case SNOW_BLOCKS_ONLY -> ground.is(Blocks.SNOW_BLOCK);
            case ALLOWED_BLOCKS, EXCLUDED_BLOCKS -> {
                String id = BuiltInRegistries.BLOCK.getKey(ground.getBlock()).toString();
                yield blocks.contains(id) == (mode == Mode.ALLOWED_BLOCKS);
            }
        };
    }
}
