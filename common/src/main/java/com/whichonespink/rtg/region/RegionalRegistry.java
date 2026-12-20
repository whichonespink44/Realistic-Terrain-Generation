package com.whichonespink.rtg.region;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Supplies regional definitions to consumers with or without a bound authoring snapshot.
 */
public final class RegionalRegistry {

    public static final ResourceKey<ConfiguredFeature<?, ?>> KEY = ResourceKey.create(Registries.CONFIGURED_FEATURE,
        Rtg.id("regional_biomes"));

    public static void register() {

        Registry.register(BuiltInRegistries.FEATURE, Rtg.id("regional_biomes"),
            new Feature<RegionalBook>(RegionalBook.CODEC) {
                @Override
                public boolean place(FeaturePlaceContext<RegionalBook> context) {

                    return false;
                }
            });
    }

    public static RegionalBook book(WorldGenLevel world, ChunkGenerator generator) {

        if (!GenerationIdentity.rtg(generator)) {
            return RegionalBook.empty();
        }

        if (generator.getBiomeSource() instanceof RtgBiomeSource source
            && source.authoring() != null) {
            return source.authoring().regions();
        }

        var features = world.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE);
        var entry = features.get(GenerationIdentity.key(generator, KEY));
        if (entry.isPresent() && entry.get().value().config() instanceof RegionalBook regions) {
            return regions;
        }

        return RegionalBook.empty();
    }
}
