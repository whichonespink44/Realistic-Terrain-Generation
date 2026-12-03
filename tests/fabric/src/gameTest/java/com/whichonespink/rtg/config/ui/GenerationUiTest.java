package com.whichonespink.rtg.config.ui;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;

/**
 * Exercises drafts and the real integrated-server request/save channel.
 */
public final class GenerationUiTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(GenerationUiTest::drafts);
        context.runOnClient(GenerationUiTest::open);
        await(context);
        var scenario = new Scenario();
        context.runOnClient(scenario::save);
        await(context);
        context.runOnClient(scenario::conflict);
        await(context);
        context.runOnClient(scenario::verify);
        System.out.println("SMOKE PASS: generation preset drafts, review, owner save and stale network edit");
    }

    private static final class Scenario {

        private GenerationPolicies original;
        private GenerationPolicies active;
        private Path root;

        private void save(Minecraft client) {

            var screen = (GenerationPolicyScreen) client.gui.screen();
            require(get(screen, "editable").equals(true), "Integrated owner may edit");
            original = (GenerationPolicies) get(screen, "original");
            active = (GenerationPolicies) get(screen, "active");
            root = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT);
            String choice = original.equals(GenerationPolicies.directorsCut()) ? "gameplay_friendly" : "directors_cut";
            click(screen, "rtg.generation.preset." + choice);
            click(screen, "rtg.generation.review");
            require((boolean) get(screen, "reviewing"), "Save requires review");
            click(screen, "rtg.generation.save");
        }

        private void conflict(Minecraft client) {

            var screen = (GenerationPolicyScreen) client.gui.screen();
            require(get(screen, "status").equals("saved"), "Real packet saves successfully");
            require(get(screen, "active").equals(active), "Save does not alter active snapshot");
            require(!get(screen, "original").equals(original), "Saved snapshot changes");
            // An external edit makes the next client request stale.
            try {
                WorldGenerationFile.load(root, original).save(original);
            }
            catch (Exception exception) {
                throw new AssertionError(exception);
            }

            String choice = original.equals(GenerationPolicies.directorsCut()) ? "directors_cut" : "gameplay_friendly";
            click(screen, "rtg.generation.preset." + choice);
            click(screen, "rtg.generation.review");
            click(screen, "rtg.generation.save");
        }

        private void verify(Minecraft client) {

            var screen = (GenerationPolicyScreen) client.gui.screen();
            require(get(screen, "status").equals("conflict"), "Stale client save is rejected");
            require(get(screen, "draft").equals(original), "Conflict preserves draft");
            require(((RtgBiomeSource) client.getSingleplayerServer().overworld().getChunkSource().getGenerator()
                .getBiomeSource()).generationPolicies().equals(active), "Active server policy remains immutable");
            client.setScreenAndShow(null);
        }
    }

    private static void drafts(Minecraft client) {

        var accepted = new AtomicReference<GenerationPolicies>();
        var screen = new GenerationPolicyScreen(null, Component.literal("Fixture"), GenerationPolicies.directorsCut(),
            accepted::set);
        client.setScreenAndShow(screen);
        click(screen, "rtg.generation.preset.gameplay_friendly");
        require(accepted.get() == null, "Preset only changes the draft");
        click(screen, "rtg.generation.review");
        click(screen, "rtg.generation.save");
        require(accepted.get().equals(GenerationPolicies.gameplayFriendly()), "Reviewed draft reaches parent");
    }

    private static void open(Minecraft client) {

        GenerationPolicyScreen.openCurrent(null);
    }

    private static void await(ClientGameTestContext context) {

        for (int i = 0; i < 100; i++) {
            var ready = new Ready();
            context.runOnClient(ready::read);
            if (ready.value) {
                return;
            }

            context.waitTicks(2);
        }

        throw new AssertionError("Generation response timed out");
    }

    private static final class Ready {

        private boolean value;

        private void read(Minecraft client) {

            value = !(boolean) get(client.gui.screen(), "waiting");
        }
    }

    private static Object get(Object screen, String name) {

        try {
            Field field = GenerationPolicyScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(screen);
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void click(GenerationPolicyScreen screen, String key) {

        String label = Component.translatable(key).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label) && button.active) {
                button.onPress(new KeyEvent(257, 0, 0));
                return;
            }
        }

        throw new AssertionError("Missing active control " + key);
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
