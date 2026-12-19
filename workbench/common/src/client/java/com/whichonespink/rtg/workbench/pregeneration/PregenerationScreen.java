package com.whichonespink.rtg.workbench.pregeneration;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Displays pregeneration progress and sends job commands to the integrated server.
 *
 * <p>The screen doesn't pause the world, allowing ChunkPregenerator to keep working. It reads
 * the controller's published status and queues start, pause, resume and cancel actions on the
 * server thread. The player's chunk supplies the centre when a new job starts.</p>
 */
public final class PregenerationScreen extends PinkScreen implements WorkbenchPanel {

    private Button start, pause, resume, cancel, size;
    private int selectedSide = 64;

    public PregenerationScreen(Screen parent) {

        super(Component.literal("Pre-generation"), parent);
    }

    private Button button(String text, int column, Runnable action) {

        int w = (width - 28) / 4;
        return addRenderableWidget(
            new WorkbenchButton(Component.literal(text), b -> action.run(), 8 + column * (w + 4), 36, w, 20));
    }

    @Override
    protected void init() {

        var job = ChunkPregenerator.view();
        if (job.active() || job.state().equals("Paused")) {
            selectedSide = job.side();
        }

        addRenderableWidget(new WorkbenchButton(Component.literal("Back"), b -> onClose(), 8, 8, 80, 20));
        size = addRenderableWidget(
            new WorkbenchButton(Component.literal(selectedSide + " x " + selectedSide + " chunks"), b -> {
                selectedSide = selectedSide == 64 ? 128 : 64;
                rebuildWidgets();
            }, 96, 8, 140, 20));
        start = button("Start", 0, () -> command("Start"));
        pause = button("Pause", 1, () -> command("Pause"));
        resume = button("Resume", 2, () -> command("Resume"));
        cancel = button("Cancel job", 3, () -> command("Cancel"));
        tick();
    }

    private void command(String action) {

        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            return;
        }

        if (minecraft.player.level().dimension() != Level.OVERWORLD) {
            return;
        }

        var pos = minecraft.player.chunkPosition();
        int side = selectedSide;
        server.execute(() -> ChunkPregenerator.command(server, action, pos.x(), pos.z(), side));
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void tick() {

        var v = ChunkPregenerator.view();
        boolean ready = minecraft.player != null && minecraft.player.level().dimension() == Level.OVERWORLD;
        size.active = !v.active() && !v.state().equals("Paused");
        start.active = ready && !v.active() && !v.state().equals("Paused");
        pause.active = v.state().equals("Running");
        resume.active = ready && !v.active() && v.state().equals("Paused");
        cancel.active = v.active() || v.state().equals("Paused");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF141818);
        var v = ChunkPregenerator.view();
        long eta = v.remainingSeconds();
        int side = v.state().equals("Idle") ? selectedSide : v.side(), total = side * side;
        String[] lines = {(side * 16) + " x " + (side * 16) + " blocks, centred on you when started.",
            "Applied settings only. Existing chunks are kept.",
            v.state() + ": " + v.done() + " / " + total + " (" + (v.done() * 100 / total) + "%) | checkpoint: " + v.saved(),
            v.detail(), v.state().equals(
            "Idle") ? "Centre captured when you press Start." : "X " + v.minX() * 16 + " to " + ((v.minX() + side) * 16 - 1) + ", Z " + v.minZ() * 16 + " to " + ((v.minZ() + side) * 16 - 1),
            "Active: " + v.seconds() / 60 + "m | remaining: " + (eta < 0 ? "estimating" : "~" + eta / 60 + "m (variable)"),
            "One target at a time, plus native generation neighbours.",
            "Waits automatically for memory, tick load and unloading.",
            "Pause/Cancel finish the current chunk, then save.",
            "Checkpoint saves may briefly pause the game.",
            "World reopening restores paused; up to 255 chunks rechecked.",
            "Temporary: render distance <=8, FPS <=60, focus pause off.",
            "Apply & Reopen clears this job with the old chunks."};
        float scale = Math.min(1f, (height - 70f) / (lines.length * 12));
        for (String line : lines) {
            scale = Math.min(scale, (width - 20f) / Math.max(1, font.width(WorkbenchText.label(line))));
        }

        g.pose().pushMatrix();
        g.pose().translate(10, 65);
        g.pose().scale(scale, scale);
        int y = 0;
        for (String line : lines) {
            g.text(font, WorkbenchText.label(line), 0, y, 0xFFF1F4EF, false);
            y += 12;
        }

        g.pose().popMatrix();
        super.extractRenderState(g, mx, my, delta);
    }
}
