package com.whichonespink.rtg.decoration.nativefeature;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.google.common.base.Suppliers;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.compat.wilderwild.WilderWildBiomes;

/**
 * Preserves established feature indices when RTG adds underground biome variants.
 *
 * <p>The lazy, memoized wrapper builds an order from the non-variant biomes first, then appends features
 * that only appear in the full set. Feature identity is used throughout, keeping established indices
 * and their decoration seeds where the resulting order is valid.
 *
 * <p>Every biome's feature order is checked before accepting the result. If another ordering requirement
 * conflicts, the original full order is retained with a warning. Non-RTG biome sources aren't wrapped.
 */
public final class CaveFeatureOrder {

    public static Supplier<List<FeatureSorter.StepFeatureData>> wrap(BiomeSource source,
                                                                     Function<Holder<Biome>, BiomeGenerationSettings> settings,
                                                                     Supplier<List<FeatureSorter.StepFeatureData>> original) {

        if (!(source instanceof RtgBiomeSource)) {
            return original;
        }

        return Suppliers.memoize(new Extension((RtgBiomeSource) source, settings, original)::get);
    }

    private record Extension(RtgBiomeSource source, Function<Holder<Biome>, BiomeGenerationSettings> settings,
                             Supplier<List<FeatureSorter.StepFeatureData>> original)
        implements Supplier<List<FeatureSorter.StepFeatureData>> {

        private List<HolderSet<PlacedFeature>> features(Holder<Biome> biome) {

            return settings.apply(biome).features();
        }

        @Override
        public List<FeatureSorter.StepFeatureData> get() {

            var all = original.get();
            var variants = source.placementDefinitions().definition("biome_relationships", BiomeRelationships.class)
                .group("underground_variants");
            if (variants.isEmpty() && !WilderWildBiomes.cavesEnabled()) {
                return all;
            }

            var established = new ArrayList<Holder<Biome>>();
            for (var biome : source.possibleBiomes()) {
                String id = biome.unwrapKey().orElseThrow().identifier().toString();
                if (!variants.contains(id) && !WilderWildBiomes.cave(id)) {
                    established.add(biome);
                }
            }

            var baseline = FeatureSorter.buildFeaturesPerStep(established, this::features, true);
            var result = new ArrayList<FeatureSorter.StepFeatureData>();
            for (int step = 0; step < all.size(); step++) {
                var ordered = new ArrayList<PlacedFeature>();
                Map<PlacedFeature, Integer> indices = new IdentityHashMap<>();
                if (step < baseline.size()) {
                    for (var feature : baseline.get(step).features()) {
                        indices.put(feature, ordered.size());
                        ordered.add(feature);
                    }
                }

                for (var feature : all.get(step).features()) {
                    if (!indices.containsKey(feature)) {
                        indices.put(feature, ordered.size());
                        ordered.add(feature);
                    }
                }

                var index = new Index(Collections.unmodifiableMap(indices));
                result.add(new FeatureSorter.StepFeatureData(List.copyOf(ordered), index::get));
            }

            // Another mod may require a new feature before an old one. Don't violate its ordering.
            if (!valid(result)) {
                Rtg.LOGGER.warn(
                    "Cave decorations require a different feature order; existing decoration seeds may change");
                return all;
            }

            return List.copyOf(result);
        }

        private boolean valid(List<FeatureSorter.StepFeatureData> steps) {

            for (var biome : source.possibleBiomes()) {
                var features = features(biome);
                for (int step = 0; step < features.size(); step++) {
                    int previous = -1;
                    for (var holder : features.get(step)) {
                        int index = steps.get(step).indexMapping().applyAsInt(holder.value());
                        if (index < previous) {
                            return false;
                        }

                        previous = index;
                    }
                }
            }

            return true;
        }
    }

    private record Index(Map<PlacedFeature, Integer> values) {

        int get(PlacedFeature feature) {

            return values.getOrDefault(feature, -1);
        }
    }

    private CaveFeatureOrder() {

    }
}
