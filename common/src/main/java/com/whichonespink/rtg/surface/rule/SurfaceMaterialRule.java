package com.whichonespink.rtg.surface.rule;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.surface.SurfaceMaterial;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Preserves the native sequence fallback when an authored base material cannot be placed.
 */
record SurfaceMaterialRule(String block) implements SurfaceRules.RuleSource {

    static final MapCodec<SurfaceMaterialRule> CODEC = Codec.STRING.fieldOf("block")
        .xmap(SurfaceMaterialRule::new, SurfaceMaterialRule::block);

    @Override
    public MapCodec<? extends SurfaceRules.RuleSource> codec() {

        return CODEC;
    }

    @Override
    public SurfaceRules.SurfaceRule apply(SurfaceRules.Context context) {

        var chunk = ((SurfaceContextAccessor) (Object) context).rtg$chunk();
        var state = SurfaceMaterial.resolve(block);
        var region = SurfaceMaterial.REGION.get();
        return new SurfaceRules.SurfaceRule() {

            private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

            @Override
            public BlockState tryApply(int x, int y, int z) {

                return SurfaceMaterial.supported(state, chunk, pos.set(x, y, z), region) ? state : null;
            }
        };
    }
}
