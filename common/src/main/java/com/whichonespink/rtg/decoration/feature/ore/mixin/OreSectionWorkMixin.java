package com.whichonespink.rtg.decoration.feature.ore.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.world.level.chunk.BulkSectionAccess;

import com.whichonespink.rtg.decoration.feature.ore.OreSectionAccess;
import com.whichonespink.rtg.decoration.feature.ore.OreSectionWork;

/**
 * Lazily attaches ore lookup and iteration helpers to a native BulkSectionAccess instance.
 * The helper lives with its owner, so separate section-access instances don't share mutable cursors.
 * Native section acquisition and release are unchanged.
 */
@Mixin(BulkSectionAccess.class)
public abstract class OreSectionWorkMixin implements OreSectionWork {

    @Unique
    private OreSectionAccess rtg$work;

    @Override
    public OreSectionAccess rtg$oreWork() {

        if (rtg$work == null) {
            rtg$work = new OreSectionAccess((BulkSectionAccess) (Object) this);
        }

        return rtg$work;
    }
}
