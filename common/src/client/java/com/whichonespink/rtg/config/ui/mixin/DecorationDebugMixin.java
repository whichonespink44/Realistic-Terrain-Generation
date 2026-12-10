package com.whichonespink.rtg.config.ui.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.gui.components.DebugScreenOverlay;

import com.whichonespink.rtg.diagnostics.DecorationDebug;

@Mixin(DebugScreenOverlay.class)
public abstract class DecorationDebugMixin {

    @ModifyVariable(method = "extractLines", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private List<String> rtg$decorationVariant(List<String> lines) {

        // Insert after vanilla splits the columns so other entries keep their positions.
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("Biome: ")) {
                String line = DecorationDebug.line();
                if (!line.isEmpty()) {
                    var decorated = new ArrayList<>(lines);
                    decorated.add(i + 1, line);
                    return decorated;
                }

                break;
            }
        }

        return lines;
    }
}
