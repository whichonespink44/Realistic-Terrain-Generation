package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.level.levelgen.SurfaceSystem;

@Mixin(SurfaceSystem.class)
public interface SurfaceDepthAccessor {

    @Invoker("getSurfaceDepth")
    int rtg$depth(int x, int z);
}
