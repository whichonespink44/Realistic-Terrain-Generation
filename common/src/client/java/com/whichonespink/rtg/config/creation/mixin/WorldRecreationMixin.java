package com.whichonespink.rtg.config.creation.mixin;

import java.io.IOException;
import java.nio.file.Files;

import com.mojang.datafixers.util.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;

/**
 * Re-create uses saved pending choices, including edits made while the world was closed.
 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldRecreationMixin {

    @Inject(method = "recreateWorldData", at = @At("RETURN"))
    private void rtg$readPolicies(LevelStorageSource.LevelStorageAccess access,
                                  CallbackInfoReturnable<Pair<LevelSettings, WorldCreationContext>> callback)
        throws IOException {

        var source = callback.getReturnValue().getSecond().selectedDimensions().overworld().getBiomeSource();
        var root = access.getLevelPath(LevelResource.ROOT);
        if (source instanceof RtgBiomeSource rtg && Files.exists(root.resolve("rtg/generation.json5"))) {
            rtg.savedGeneration(WorldGenerationFile.load(root,
                GenerationPolicies.fromDefaults(WorldgenConfig.current())).policies());
        }
    }
}
