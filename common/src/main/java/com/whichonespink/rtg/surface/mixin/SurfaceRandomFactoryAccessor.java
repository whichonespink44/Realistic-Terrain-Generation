package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Exposes the two seeds held by vanilla's xoroshiro positional random factory.
 * SurfaceGradientPreparationMixin passes them to PositionalGradientCondition to reproduce the native draw.
 *
 * <p>Reading these seeds doesn't advance random state. The preparation hook accepts only the exact expected
 * factory class, and the optimization plugin enables this accessor with the gradient replacement.
 */
@Mixin(XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class)
public interface SurfaceRandomFactoryAccessor {

    @Accessor("seedLo")
    long rtg$seedLo();

    @Accessor("seedHi")
    long rtg$seedHi();
}
