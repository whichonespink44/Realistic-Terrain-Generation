package com.whichonespink.rtg.config.creation.mixin;

import java.nio.file.Path;
import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.creation.CreationSelection;
import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Keeps RTG's per-world creation choices on Minecraft's world creation screen.
 *
 * <p>The selection is initialised from the biome source when available, otherwise from configured defaults.
 * Creating the world copies it to the RTG biome source. Default world creation already uses RTG's overworld,
 * and the player can still choose another preset afterwards.
 *
 * <p>Re-creating an RTG world restores its original creation context and labels it as the Default world type.
 * This avoids replacing custom dimensions with the registered preset's dimensions.
 */
@Mixin(CreateWorldScreen.class)
public abstract class WorldCreationMixin implements CreationSelection {

    @Unique
    private GenerationPolicies rtg$generation;

    @Override
    public GenerationPolicies rtg$generation() {

        if (rtg$generation == null) {
            var generator = ((CreateWorldScreen) (Object) this).getUiState().getSettings().selectedDimensions().overworld();
            if (generator.getBiomeSource() instanceof RtgBiomeSource source && source.savedGeneration() != null) {
                rtg$generation = source.savedGeneration();
            }
            else {
                rtg$generation = GenerationPolicies.fromDefaults(WorldgenConfig.current());
            }
        }

        return rtg$generation;
    }

    @Override
    public void rtg$generation(GenerationPolicies policies) {

        rtg$generation = policies;
    }

    @Unique
    private Map<String, String> rtg$addons;

    @Override
    public Map<String, String> rtg$addons() {

        if (rtg$addons == null) {
            var generator = ((CreateWorldScreen) (Object) this).getUiState().getSettings().selectedDimensions().overworld();
            rtg$addons = Map.of();
            if (generator.getBiomeSource() instanceof RtgBiomeSource source) {
                rtg$addons = source.addonCreation();
            }
        }

        return rtg$addons;
    }

    @Override
    public void rtg$addons(Map<String, String> settings) {

        rtg$addons = Map.copyOf(settings);
    }

    @Unique
    private CreationSettings rtg$creation;

    @Override
    public CreationSettings rtg$creation() {

        if (rtg$creation == null) {
            var generator = ((CreateWorldScreen) (Object) this).getUiState().getSettings().selectedDimensions().overworld();
            if (generator.getBiomeSource() instanceof RtgBiomeSource source
                && source.creation() != null) {
                rtg$creation = source.creation();
            }
            else {
                rtg$creation = WorldgenConfig.current().worldCreation();
            }
        }

        return rtg$creation;
    }

    @Override
    public void rtg$creation(CreationSettings settings) {

        rtg$creation = settings;
    }

    @Inject(method = "onCreate", at = @At("HEAD"))
    private void rtg$saveCreation(CallbackInfo callback) {

        var generator = ((CreateWorldScreen) (Object) this).getUiState().getSettings().selectedDimensions().overworld();
        if (generator.getBiomeSource() instanceof RtgBiomeSource source) {
            source.savedGeneration(rtg$generation());
            source.creation(rtg$creation());
            source.addonCreation(rtg$addons());
        }
    }

    // Vanilla rebuilds known presets during construction. Restore the source context
    // and label the world as Default, so legacy/custom RTG dimensions survive Re-create.
    @Inject(method = "createFromExisting", at = @At("RETURN"))
    private static void rtg$recognise(Minecraft minecraft, Runnable close,
                                      LevelSettings settings,
                                      WorldCreationContext context, Path packs,
                                      CallbackInfoReturnable<CreateWorldScreen> cir) {

        if (context.selectedDimensions().overworld() instanceof NoiseBasedChunkGenerator noise && GenerationIdentity.rtg(
            noise.generatorSettings())) {
            var state = cir.getReturnValue().getUiState();
            state.getNormalPresetList().stream().filter(p -> p.preset().is(WorldPresets.NORMAL))
                .findFirst().ifPresent(p -> {
                    var access = (WorldCreationStateAccessor) (Object) state;
                    access.rtg$worldType(p);
                    access.rtg$settings(context);
                });
        }
    }
}
