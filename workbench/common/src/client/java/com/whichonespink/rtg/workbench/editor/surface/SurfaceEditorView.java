package com.whichonespink.rtg.workbench.editor.surface;

import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.surface.SurfaceMaterial;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditorView;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Connects surface controls to screen navigation, block search and biome information.
 *
 * <p>WorkbenchScreen implements the widgets and reports whether a water treatment is preserved
 * by the loaded data. SurfaceEditor owns the editing rules and updates the shared draft.</p>
 */
public interface SurfaceEditorView extends WorkbenchEditorView {

    default void material(Identifier id, Runnable action) {

        var block = BuiltInRegistries.BLOCK.getValue(id);
        var state = block.defaultBlockState();
        String title = block.getName().getString() + " / " + id;
        String reason = SurfaceMaterial.restriction(state);
        if (!reason.isEmpty()) {
            materialRow(title, false, reason, action);
            return;
        }

        materialRow(title, true, warning(state), action);
    }

    void materialRow(String title, boolean enabled, String tooltip, Runnable action);

    private static String warning(BlockState state) {

        if (state.getBlock() instanceof FallingBlock) {
            return "Requires supporting terrain.";
        }

        if (state.getBlock() instanceof LeavesBlock) {
            return "Leaves may decay after generation.";
        }

        if (state.is(Blocks.ICE)) {
            return "May melt under bright block lighting.";
        }

        if (state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH)) {
            return "May turn back into dirt.";
        }

        if (state.is(Blocks.POWDER_SNOW)) {
            return "Entities may sink into powder snow.";
        }

        if (state.is(Blocks.MAGMA_BLOCK)) {
            return "Can damage entities standing on it.";
        }

        if (state.getBlock() instanceof SlabBlock || state.is(Blocks.SOUL_SAND)) {
            return "Partial height may affect decoration and snow placement.";
        }

        return "";
    }

    String selectedBiome();

    WorkbenchSection section();

    void search(String value, String hint, Consumer<String> change);

    // No live server means the policy explanation isn't available.
    Boolean waterPreserved(String key, boolean bed);
}
