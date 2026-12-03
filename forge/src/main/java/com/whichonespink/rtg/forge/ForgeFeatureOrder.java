package com.whichonespink.rtg.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import net.minecraftforge.common.util.ClearableLazy;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.decoration.nativefeature.CaveFeatureOrder;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAttachments;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;

/**
 * Keeps RTG's feature order and attachments refreshable after Forge applies biome modifiers.
 * The original loader cache is invalidated alongside the derived order. Shared ordering algorithms stay unchanged.
 */
public final class ForgeFeatureOrder {

    private final BiomeSource source;
    private final Function<Holder<Biome>, BiomeGenerationSettings> settings;
    private final ClearableLazy<List<FeatureSorter.StepFeatureData>> original;
    private final ClearableLazy<List<FeatureSorter.StepFeatureData>> order = ClearableLazy.concurrentOf(this::build);
    private List<Attachment> attachments = List.of();
    private NativeFeatureAttachments snapshot;

    public ForgeFeatureOrder(BiomeSource source, Function<Holder<Biome>, BiomeGenerationSettings> settings,
                             ClearableLazy<List<FeatureSorter.StepFeatureData>> original) {

        this.source = source;
        this.settings = settings;
        this.original = original;
    }

    public ClearableLazy<List<FeatureSorter.StepFeatureData>> order() {

        return order;
    }

    public void refresh() {

        original.invalidate();
        snapshot = null;
        order.invalidate();
    }

    private List<FeatureSorter.StepFeatureData> build() {

        var baseline = CaveFeatureOrder.wrap(source, settings, original).get();
        if (attachments.isEmpty()) {
            return baseline;
        }

        snapshot = new NativeFeatureAttachments(settings, baseline, attachments);
        return snapshot.steps();
    }

    public void attach(List<Attachment> requested) {

        if (!attachments.isEmpty()) {
            throw new IllegalStateException("Native feature attachments are already bound");
        }

        var active = new ArrayList<Attachment>();
        for (Attachment attachment : requested) {
            if (source.possibleBiomes().contains(attachment.biome())) {
                active.add(attachment);
            }
        }

        if (!active.isEmpty()) {
            attachments = List.copyOf(active);
            order.invalidate();
            order.get();
        }
    }

    public BiomeGenerationSettings settings(Holder<Biome> biome) {

        if (attachments.isEmpty()) {
            return settings.apply(biome);
        }

        order.get();
        return snapshot.settings(biome);
    }

    public String identity(PlacedFeature feature) {

        if (attachments.isEmpty()) {
            return null;
        }

        order.get();
        return snapshot.identity(feature);
    }
}
