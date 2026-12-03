package com.whichonespink.rtg.decoration.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAttachments;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;

/**
 * Installs resolved native-feature attachments on a chunk generator.
 *
 * <p>Only attachments for the source's possible biomes are included. NativeFeatureAttachments builds the
 * replacement settings function and feature order while retaining existing feature indices. Once a
 * nonempty snapshot is bound, another binding is rejected.
 *
 * <p>The NativeFeatureAccess bridge also exposes the current order and generator-local policy ids used
 * when placed features have no registry identity.
 */
@Mixin(ChunkGenerator.class)
public abstract class NativeFeatureAttachmentMixin implements NativeFeatureAccess {

    @Shadow
    @Final
    @Mutable
    private Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep;
    @Shadow
    @Final
    @Mutable
    private Function<Holder<Biome>, BiomeGenerationSettings> generationSettingsGetter;
    @Unique
    private NativeFeatureAttachments rtg$attachments;

    @Override
    public void rtg$attachFeatures(List<Attachment> attachments) {

        if (rtg$attachments != null) {
            throw new IllegalStateException("Native feature attachments are already bound");
        }

        var possible = ((ChunkGenerator) (Object) this).getBiomeSource().possibleBiomes();
        var active = new ArrayList<Attachment>();
        for (var attachment : attachments) {
            if (possible.contains(attachment.biome())) {
                active.add(attachment);
            }
        }

        if (active.isEmpty()) {
            return;
        }

        rtg$attachments = new NativeFeatureAttachments(generationSettingsGetter, featuresPerStep.get(), active);
        generationSettingsGetter = rtg$attachments::settings;
        featuresPerStep = rtg$attachments::steps;
    }

    @Override
    public List<FeatureSorter.StepFeatureData> rtg$featureOrder() {

        return featuresPerStep.get();
    }

    @Override
    public String rtg$attachmentId(PlacedFeature feature) {

        return rtg$attachments == null ? null : rtg$attachments.identity(feature);
    }
}
