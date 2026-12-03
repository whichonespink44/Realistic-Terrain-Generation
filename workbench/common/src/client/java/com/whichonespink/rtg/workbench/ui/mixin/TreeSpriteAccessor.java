package com.whichonespink.rtg.workbench.ui.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.renderer.texture.SpriteContents;

/**
 * Read-only sprite pixels for Workbench thumbnails; ownership stays with the atlas.
 */
@Mixin(SpriteContents.class)
public interface TreeSpriteAccessor {

    @Accessor("originalImage")
    NativeImage rtg$originalImage();
}
