package com.whichonespink.rtg.terrain.mixin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;

import com.whichonespink.rtg.generation.noise.DensityGraphMapper;
import com.whichonespink.rtg.generation.noise.DensityPreparationSizing;
import com.whichonespink.rtg.generation.noise.DensityWrapperCache;

/**
 * Uses RTG's graph mapper when a NoiseChunk prepares terrain and climate functions.
 *
 * <p>The constructor checks the generator settings before enabling this path. Its mapper still uses the
 * chunk's native wrapping visitor, but can reuse shared parts of the density graph across the intercepted
 * calls. Generators outside that path retain Minecraft's normal traversal.
 *
 * <p>Shared mapper locals last for one constructor or cachedClimateSampler invocation. Preparation
 * hashes and traversal tables can then be released, while the resulting wrappers remain owned by the
 * chunk. Failed mapping calls discard borrowed traversal tables, which have no pool owner while in use.
 * Nested climate preparation leaves wrapper cleanup to the scope that started it.
 *
 * <p>The wrapper map is replaced only when it's an empty, ordinary HashMap. An existing replacement
 * from another mod is left intact. Diagnostic switches can disable mapping, preparation reuse or
 * individual caches without changing the mixin targets.
 */
@Mixin(NoiseChunk.class)
public abstract class DensityGraphMappingMixin {

    @Shadow
    @Final
    @Mutable
    private Map<DensityFunction, DensityFunction> wrapped;
    @Unique
    private boolean rtg$mapGraph;
    @Unique
    private boolean rtg$chunkColumns;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void rtg$finishPreparation(CallbackInfo callback,
                                       @Share("rtg$preparation") LocalRef<DensityGraphMapper> preparation) {

        var mapper = preparation.get();
        if (mapper != null) {
            mapper.close();
        }

        if (wrapped instanceof DensityWrapperCache cache) {
            cache.finishPreparation();
        }
    }

    @Inject(method = "cachedClimateSampler", at = @At("RETURN"))
    private void rtg$finishClimateMapping(CallbackInfoReturnable<Climate.Sampler> callback,
                                          @Share("rtg$preparation") LocalRef<DensityGraphMapper> preparation) {

        var mapper = preparation.get();
        if (mapper != null) {
            mapper.close();
        }
    }

    @WrapMethod(method = "cachedClimateSampler")
    private Climate.Sampler rtg$climatePreparation(NoiseRouter router, List<Climate.ParameterPoint> targets,
                                                   Operation<Climate.Sampler> original) {

        if (!(wrapped instanceof DensityWrapperCache cache)) {
            return original.call(router, targets);
        }

        var sizes = DensityPreparationSizing.forClimateRouter(router);
        boolean started = cache.beginPreparation(sizes.wrappers(), sizes.hashes());
        try {
            Climate.Sampler result = original.call(router, targets);
            if (started) {
                sizes.recordClimateWrappers(cache);
            }

            return result;
        }
        finally {

            // Nested calls share the outer preparation scope, including constructor preparation.
            if (started) {
                cache.finishPreparation();
            }
        }
    }

    @Unique
    private static boolean rtg$usesTerrainRouter(NoiseGeneratorSettings settings) {

        // NoiseChunk receives settings directly, including unregistered Workbench previews.
        if (!(settings.noiseRouter().erosion() instanceof DensityFunctions.HolderHolder region)) {
            return false;
        }

        var key = region.function().unwrapKey().orElse(null);
        if (key == null) {
            return false;
        }

        var id = key.identifier();
        return id.getNamespace().equals("rtg")
            && (id.getPath().equals("terrain/complete/region") || id.getPath().equals("baseline_v1/terrain/complete/region"));
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private NoiseRouter rtg$router(NoiseRouter router, DensityFunction.Visitor visitor, Operation<NoiseRouter> original,
                                   @Local(argsOnly = true) NoiseGeneratorSettings settings,
                                   @Share("rtg$preparation") LocalRef<DensityGraphMapper> preparation) {

        // Internal diagnostic switch for exact baseline comparisons, not a saved world setting.
        rtg$mapGraph = rtg$usesTerrainRouter(settings) && !Boolean.getBoolean("rtg.disableDensityGraphMapping");
        rtg$chunkColumns = !Boolean.getBoolean("rtg.disableChunkDensityCache");
        if (!rtg$mapGraph) {
            return original.call(router, visitor);
        }

        var sizes = DensityPreparationSizing.forRouter(router);

        // Preserve another mod's replacement map and any entries installed before this point.
        if (!Boolean.getBoolean("rtg.disableDensityWrapperCache")
            && wrapped.getClass() == HashMap.class && wrapped.isEmpty()) {
            wrapped = new DensityWrapperCache(sizes.persistentWrappers(), sizes.hashes(), sizes.temporaryWrappers());
        }

        boolean reuse = !Boolean.getBoolean("rtg.disableDensityPreparationReuse");
        var mapper = DensityGraphMapper.forChunk(visitor, rtg$chunkColumns, reuse, sizes);
        if (reuse) {
            preparation.set(mapper);
        }

        NoiseRouter result = mapper.map(router);
        DensityWrapperCache cache = null;
        if (wrapped instanceof DensityWrapperCache wrapperCache) {
            cache = wrapperCache;
        }

        sizes.record(mapper, cache);
        return result;
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction rtg$function(DensityFunction function, DensityFunction.Visitor visitor,
                                         Operation<DensityFunction> original,
                                         @Share("rtg$preparation") LocalRef<DensityGraphMapper> preparation) {

        if (!rtg$mapGraph) {
            return original.call(function, visitor);
        }

        boolean reuse = !Boolean.getBoolean("rtg.disableDensityPreparationReuse");
        var mapper = preparation.get();
        if (mapper == null) {
            mapper = new DensityGraphMapper(visitor, rtg$chunkColumns, reuse);
            if (reuse) {
                preparation.set(mapper);
            }
        }

        return mapper.apply(function);
    }

    @WrapOperation(method = "cachedClimateSampler", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction rtg$climateFunction(DensityFunction function, DensityFunction.Visitor visitor,
                                                Operation<DensityFunction> original,
                                                @Local(argsOnly = true) NoiseRouter router,
                                                @Share("rtg$preparation") LocalRef<DensityGraphMapper> preparation) {

        if (!rtg$mapGraph) {
            return original.call(function, visitor);
        }

        boolean reuse = !Boolean.getBoolean("rtg.disableDensityPreparationReuse");
        if (!reuse) {
            return new DensityGraphMapper(visitor, rtg$chunkColumns, false).apply(function);
        }

        var sizes = DensityPreparationSizing.forClimateRouter(router);
        var mapper = preparation.get();
        if (mapper == null) {
            mapper = DensityGraphMapper.forClimate(visitor, rtg$chunkColumns, sizes);
            preparation.set(mapper);
        }

        DensityFunction result = mapper.apply(function);
        sizes.recordMapper(mapper);
        return result;
    }

}
