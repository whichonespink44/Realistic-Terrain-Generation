package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.carver.CarvingContext;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.RiverBedSupport;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.protection.CarverSurfaceProtection;
import com.whichonespink.rtg.generation.protection.CarvingProtection;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Attaches one CarverSurfaceProtection instance to each newly constructed carving context.
 * Its enabled flag captures the RTG biome source check and protectSurfaceFromCarvers setting at construction.
 *
 * <p>The instance keeps nominal column heights for this context's lifetime and serves the query used by
 * CarverRoofMixin. Riverbed support remains independent of surface cave restrictions.
 */
@Mixin(CarvingContext.class)
public abstract class CarvingContextMixin implements CarvingProtection {

    @Unique
    private CarverSurfaceProtection rtg$protection;

    @Unique
    private RiverBedSupport rtg$riverBed;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void rtg$init(NoiseBasedChunkGenerator generator, RegistryAccess registry, LevelHeightAccessor height,
                          NoiseChunk noise, RandomState random, SurfaceRules.RuleSource rule, CallbackInfo callback) {

        boolean enabled = GenerationProtection.active(generator)
            && WorldGenerationPolicies.get(generator).features().protectSurfaceFromCarvers();
        boolean ravines = GenerationProtection.active(generator)
            && WorldGenerationPolicies.get(generator).protectSurfaceFromRavines();
        rtg$protection = new CarverSurfaceProtection(enabled, ravines, random);
        var routing = RiverRouting.find(random.sampler().weirdness());
        if (GenerationProtection.active(generator) && routing != null) {
            rtg$riverBed = new RiverBedSupport(routing, random.sampler().depth(),
                generator.generatorSettings().value().seaLevel(), true);
        }
    }

    @Override
    public boolean rtg$protect(int x, int y, int z, boolean canyon) {

        return (rtg$riverBed != null && rtg$riverBed.supports(x, y, z))
            || rtg$protection.protect(x, y, z, canyon);
    }

    @Override
    public boolean rtg$protect(int x, int y, int z) {

        return rtg$protect(x, y, z, false);
    }
}
