package com.whichonespink.rtg.surface.mixin;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.SurfaceSystem;

import com.whichonespink.rtg.surface.biome.SurfaceBleed;

/**
 * Connects the current shore blend to the native surface-rule context.
 * It replaces the painting biome lookup and expands the possible-biome set together.
 *
 * <p>Including donor biomes prevents preparation from discarding a palette that the blend can select.
 * The scope mixin owns the blend's lifetime. Calls without a relevant blend keep the original arguments,
 * and the substituted lookup doesn't change stored biome data.
 */
@Mixin(SurfaceSystem.class)
public class SurfaceBleedMixin {

    @ModifyArgs(method = "buildSurface", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;<init>("
            + "Lnet/minecraft/world/level/levelgen/SurfaceSystem;Lnet/minecraft/world/level/levelgen/RandomState;"
            + "Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/NoiseChunk;"
            + "Ljava/util/function/Function;Lnet/minecraft/world/level/levelgen/WorldGenerationContext;"
            + "Ljava/util/Set;)V"))
    private void rtg$surfacePalette(Args args) {

        var blend = SurfaceBleed.CURRENT.get();
        Set<Holder<Biome>> possible = args.get(6);
        if (blend != null && blend.relevant(possible)) {
            args.set(4, blend.painter(args.get(4)));
            args.set(6, blend.withDonors(possible));
        }
    }
}
