package com.whichonespink.rtg.workbench.nursery;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Small capture/render experiment; catalogue and recipe editing are deliberately separate.
 */
public final class TreeCaptureScreen extends PinkScreen implements WorkbenchPanel {

    private static final Identifier TEXTURE = Rtg.id("workbench/tree_capture");
    private static final TreeType[] SAMPLES = {TreeType.QUERCUS_ROBUR, TreeType.RHIZOPHORA_MUCRONATA,
        TreeType.SALIX_MYRTILLOIDES, TreeType.PINUS_PONDEROSA, TreeType.SOCOTRA, TreeType.VANILLA_MEGA_JUNGLE};
    private CompletableFuture<TreeSpecimenCapture.Snapshot> pending;
    private DynamicTexture texture;
    private String status = "Choose a tree to capture in empty sky above nearby loaded chunks.";
    private String title = "Tree capture prototype";
    private boolean closed;

    private record Capture(ServerLevel level, BlockPos centre, TreeType tree)
        implements Supplier<TreeSpecimenCapture.Snapshot> {

        @Override
        public TreeSpecimenCapture.Snapshot get() {

            return TreeSpecimenCapture.capture(level, centre, tree);
        }
    }

    public TreeCaptureScreen(Screen parent) {

        super(Component.literal("Tree capture prototype"), parent);
    }

    @Override
    protected void init() {

        closed = false;
        int y = 40;
        for (TreeType tree : SAMPLES) {
            Button button = new WorkbenchButton(Component.literal(TreeNames.label(tree)), this::choose, 8, y, 240,
                20);
            addRenderableWidget(button);
            y += 24;
        }

        addRenderableWidget(
            new WorkbenchButton(Component.literal("Back"), this::back, 8, height - 28, 100, 20));
    }

    private void back(Button button) {

        onClose();
    }

    private void choose(Button button) {

        if (pending != null) {
            return;
        }

        for (TreeType tree : SAMPLES) {
            if (TreeNames.label(tree).equals(button.getMessage().getString())) {
                capture(tree);
                return;
            }
        }
    }

    public void capture(TreeType tree) {

        try {
            var server = WorkbenchWorldAccess.requireLocal(minecraft);
            if (closed || pending != null || WorldRegeneration.busy() || minecraft.player == null ||
                !minecraft.player.level().dimension().equals(Level.OVERWORLD)) {
                throw new IllegalStateException("Capture requires an idle local Overworld session");
            }

            releaseTexture();
            title = TreeNames.label(tree);
            status = "Capturing on the server thread...";
            pending = server.submit(new Capture(server.overworld(), minecraft.player.blockPosition(), tree));
        }
        catch (RuntimeException exception) {
            status = exception.getMessage();
        }
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void tick() {

        super.tick();
        if (pending == null || !pending.isDone()) {
            return;
        }

        try {
            TreeSpecimenCapture.Snapshot snapshot = pending.join();
            long started = System.nanoTime();
            var image = TreeSpecimenImage.render(minecraft, snapshot, 512);
            releaseTexture();
            texture = new DynamicTexture(TreeCaptureScreen::textureName, image);
            minecraft.getTextureManager().register(TEXTURE, texture);
            status = snapshot.blocks().size() + " blocks | capture " + snapshot.elapsedNanos() / 1_000_000 +
                " ms | render " + (System.nanoTime() - started) / 1_000_000 + " ms";
            Rtg.LOGGER.info("Tree preview {}: {}", snapshot.tree(), status);
        }
        catch (RuntimeException exception) {
            status = "Capture failed: " + exception.getMessage();
            Rtg.LOGGER.error("Tree preview failed", exception);
        }
        finally {
            pending = null;
        }
    }

    private static String textureName() {

        return "RTG tree capture";
    }

    private void releaseTexture() {

        if (texture != null) {
            minecraft.getTextureManager().release(TEXTURE);
            texture = null;
        }
    }

    @Override
    public void removed() {

        closed = true;
        releaseTexture();
        // A running capture must finish its server-thread cleanup even if this screen closes.
        pending = null;
        super.removed();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        graphics.fill(0, 0, width, height, 0xFF141818);
        WorkbenchText.heading(graphics, font, title, 8, 12, width - 16, 0xFFB8DB85);
        graphics.text(font, WorkbenchText.label(status), 8, height - 45, 0xFFBBC6C3, false);
        if (texture != null) {
            int side = Math.max(1, Math.min(width - 270, height - 90));
            graphics.blit(TEXTURE, 260, 36, 260 + side, 36 + side, 0, 1, 0, 1);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }
}
