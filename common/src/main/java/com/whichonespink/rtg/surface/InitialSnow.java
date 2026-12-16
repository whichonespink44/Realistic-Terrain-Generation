package com.whichonespink.rtg.surface;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.Rtg;

/** Keeps initial snow layers inside the painted snowfields of tagged biomes. */
public final class InitialSnow {

    private static final TagKey<Biome> SNOW_BLOCKS_ONLY = TagKey.create(Registries.BIOME,
        Rtg.id("initial_snow_on_snow_blocks"));

    private InitialSnow() {

    }

    public static boolean allowsLayer(Holder<Biome> biome, BlockState ground, boolean restrict) {

        return !restrict || ground.is(Blocks.SNOW_BLOCK) || !biome.is(SNOW_BLOCKS_ONLY);
    }
}
