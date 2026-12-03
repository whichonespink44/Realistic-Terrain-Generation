package com.whichonespink.rtg.neoforge.mixin;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import net.neoforged.neoforge.common.util.Lazy;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;
import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;
import com.whichonespink.rtg.neoforge.NeoForgeFeatureOrder;

/**
 * Bridges RTG feature attachments to NeoForge's invalidatable generator cache.
 */
@Mixin(ChunkGenerator.class)
public abstract class NeoForgeFeatureOrderMixin implements NativeFeatureAccess {

    @Shadow
    @Final
    @Mutable
    private Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep;
    @Shadow
    @Final
    @Mutable
    private Function<Holder<Biome>, BiomeGenerationSettings> generationSettingsGetter;
    @Unique
    private NeoForgeFeatureOrder rtg$order;

    @Inject(method = "<init>(Lnet/minecraft/world/level/biome/BiomeSource;Ljava/util/function/Function;)V",
        at = @At("RETURN"))
    private void rtg$initialize(BiomeSource source, Function<Holder<Biome>, BiomeGenerationSettings> settings,
                                CallbackInfo callback) {

        rtg$order = new NeoForgeFeatureOrder(source, settings,
            (Lazy<List<FeatureSorter.StepFeatureData>>) featuresPerStep);
        featuresPerStep = rtg$order.order();
        generationSettingsGetter = rtg$order::settings;
    }

    @Inject(method = "refreshFeaturesPerStep", at = @At("HEAD"))
    private void rtg$refresh(CallbackInfo callback) {

        rtg$order.refresh();
    }

    @Override
    public void rtg$attachFeatures(List<Attachment> attachments) {

        rtg$order.attach(attachments);
    }

    @Override
    public List<FeatureSorter.StepFeatureData> rtg$featureOrder() {

        return featuresPerStep.get();
    }

    @Override
    public String rtg$attachmentId(PlacedFeature feature) {

        return rtg$order.identity(feature);
    }
}
