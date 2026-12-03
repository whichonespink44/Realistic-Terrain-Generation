package com.whichonespink.rtg.decoration.nativefeature;

import java.util.List;

import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.definition.NativeFeatureDefinitions.Attachment;

/**
 * Exposes a generator's native-feature attachments through its mixin.
 *
 * <p>Resolved definitions supply attachments at generator binding time. Callers can inspect the resulting
 * feature order and recover a policy id for an attached feature that has no registry id.
 *
 * <p>NativeFeatureAttachmentMixin implements this bridge on ChunkGenerator. It isn't a global feature
 * registry, and attachment identities belong to that generator.
 */
public interface NativeFeatureAccess {

    void rtg$attachFeatures(List<Attachment> attachments);

    List<FeatureSorter.StepFeatureData> rtg$featureOrder();

    String rtg$attachmentId(PlacedFeature feature);
}
