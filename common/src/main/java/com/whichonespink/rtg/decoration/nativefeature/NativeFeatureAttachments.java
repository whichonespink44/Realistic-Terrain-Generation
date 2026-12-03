package com.whichonespink.rtg.decoration.nativefeature;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;

/**
 * Builds a generator-local snapshot of additional native biome features.
 *
 * <p>Existing global feature indices and object identities are retained. New features are appended to
 * their steps, and affected biome settings are rebuilt in that global order while preserving carvers.
 * Unaffected biomes continue to use the original settings function.
 *
 * <p>Identity maps connect biome and placed-feature objects to the compiled settings and policy ids.
 * The completed snapshot is immutable and is installed by NativeFeatureAttachmentMixin during binding.
 */
public final class NativeFeatureAttachments {

    private final Function<Holder<Biome>, BiomeGenerationSettings> original;
    private final Map<Biome, BiomeGenerationSettings> settings;
    private final List<FeatureSorter.StepFeatureData> steps;
    private final Map<PlacedFeature, String> identities;

    public NativeFeatureAttachments(Function<Holder<Biome>, BiomeGenerationSettings> original,
                                    List<FeatureSorter.StepFeatureData> baseline, List<Attachment> attachments) {

        this.original = original;
        var ordered = new ArrayList<List<PlacedFeature>>();
        var indices = new ArrayList<IdentityHashMap<PlacedFeature, Integer>>();
        for (var step : baseline) {
            ordered.add(new ArrayList<>(step.features()));
            var index = new IdentityHashMap<PlacedFeature, Integer>();
            for (int position = 0; position < step.features().size(); position++) {
                index.put(step.features().get(position), position);
            }

            indices.add(index);
        }

        var perBiome = new IdentityHashMap<Biome, List<Attachment>>();
        var identity = new IdentityHashMap<PlacedFeature, String>();
        for (var attachment : attachments) {
            while (ordered.size() <= attachment.step()) {
                ordered.add(new ArrayList<>());
                indices.add(new IdentityHashMap<>());
            }

            var list = ordered.get(attachment.step());
            var index = indices.get(attachment.step());
            var feature = attachment.feature().value();
            if (!index.containsKey(feature)) {
                index.put(feature, list.size());
                list.add(feature);
            }

            identity.put(feature, attachment.policyId());
            var entries = perBiome.get(attachment.biome().value());
            if (entries == null) {
                entries = new ArrayList<>();
                perBiome.put(attachment.biome().value(), entries);
            }

            entries.add(attachment);
        }

        var compiled = new IdentityHashMap<Biome, BiomeGenerationSettings>();
        for (var entries : perBiome.values()) {
            var biome = entries.getFirst().biome();
            var nativeSettings = original.apply(biome);
            var lists = new ArrayList<List<Holder<PlacedFeature>>>();
            for (var nativeStep : nativeSettings.features()) {
                var copy = new ArrayList<Holder<PlacedFeature>>();
                for (var feature : nativeStep) {
                    copy.add(feature);
                }

                lists.add(copy);
            }

            boolean changed = false;
            for (var entry : entries) {
                while (lists.size() <= entry.step()) {
                    lists.add(new ArrayList<>());
                }

                var list = lists.get(entry.step());
                boolean present = false;
                for (var feature : list) {
                    if (feature.value() == entry.feature().value()) {
                        present = true;
                        break;
                    }
                }

                if (!present) {
                    list.add(entry.feature());
                    changed = true;
                }
            }

            if (!changed) {
                compiled.put(biome.value(), nativeSettings);
                continue;
            }

            var builder = new BiomeGenerationSettings.PlainBuilder();
            for (var carver : nativeSettings.getCarvers()) {
                builder.addCarver(carver);
            }

            for (int step = 0; step < lists.size(); step++) {

                // Insert references to established features at their existing global index.
                var comparator = new FeatureOrder(indices.get(step));
                lists.get(step).sort(comparator);
                for (var feature : lists.get(step)) {
                    builder.addFeature(step, feature);
                }
            }

            compiled.put(biome.value(), builder.build());
        }

        var compiledSteps = new ArrayList<FeatureSorter.StepFeatureData>();
        for (int step = 0; step < ordered.size(); step++) {
            var index = new Index(Collections.unmodifiableMap(indices.get(step)));
            compiledSteps.add(new FeatureSorter.StepFeatureData(List.copyOf(ordered.get(step)), index::get));
        }

        settings = Collections.unmodifiableMap(compiled);
        steps = List.copyOf(compiledSteps);
        identities = Collections.unmodifiableMap(identity);
    }

    public BiomeGenerationSettings settings(Holder<Biome> biome) {

        var value = settings.get(biome.value());
        return value == null ? original.apply(biome) : value;
    }

    public List<FeatureSorter.StepFeatureData> steps() {

        return steps;
    }

    public String identity(PlacedFeature feature) {

        return identities.get(feature);
    }

    private record Index(Map<PlacedFeature, Integer> values) {

        int get(PlacedFeature feature) {

            return values.getOrDefault(feature, -1);
        }
    }

    private record FeatureOrder(Map<PlacedFeature, Integer> indices)
        implements java.util.Comparator<Holder<PlacedFeature>> {

        @Override
        public int compare(Holder<PlacedFeature> first, Holder<PlacedFeature> second) {

            return Integer.compare(indices.get(first.value()), indices.get(second.value()));
        }
    }
}
