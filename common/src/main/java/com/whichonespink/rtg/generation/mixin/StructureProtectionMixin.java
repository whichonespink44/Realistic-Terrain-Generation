package com.whichonespink.rtg.generation.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.levelgen.structure.Structure;

import com.whichonespink.rtg.generation.protection.StructurePlacementPolicy;

/**
 * Passes validated native structure candidates through StructurePlacementPolicy.
 * The policy owns exposure checks, config decisions and reuse of any assembled pieces.
 *
 * <p>The return value is replaced only when the policy supplies a different Optional instance.
 * Unchanged candidates keep the original return path.
 */
@Mixin(Structure.class)
public abstract class StructureProtectionMixin {

    @Inject(method = "findValidGenerationPoint", at = @At("RETURN"), cancellable = true)
    private void rtg$exposure(Structure.GenerationContext context,
                              CallbackInfoReturnable<Optional<Structure.GenerationStub>> callback) {

        var original = callback.getReturnValue();
        var filtered = StructurePlacementPolicy.filter((Structure) (Object) this, context, original);
        if (filtered != original) {
            callback.setReturnValue(filtered);
        }
    }
}
