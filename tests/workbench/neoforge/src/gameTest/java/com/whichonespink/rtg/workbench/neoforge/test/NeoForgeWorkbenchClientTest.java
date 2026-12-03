package com.whichonespink.rtg.workbench.neoforge.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Checks client registration and option recovery without opening user worlds.
 */
@Mod(value = "rtg_workbench_test", dist = Dist.CLIENT)
public final class NeoForgeWorkbenchClientTest {

    private int ticks;
    private boolean done;
    private final List<String> messages = new ArrayList<>();

    public NeoForgeWorkbenchClientTest() {

        if (Boolean.getBoolean("rtg.workbench.inworld")) {
            NeoForge.EVENT_BUS.addListener(new NeoForgeWorkbenchInWorldTest()::tick);
        }
        else {
            WorkbenchClientCheckRun.initialise();
            NeoForge.EVENT_BUS.addListener(this::tick);
        }
    }

    private void tick(ClientTickEvent.Post event) {

        Minecraft client = Minecraft.getInstance();
        if (done) {
            return;
        }

        ticks++;
        if (ticks > 1200) {
            var failure = new AssertionError("Workbench client readiness timed out: screen="
                + client.gui.screen() + ", overlay=" + client.gui.overlay());
            WorkbenchClientCheckRun.failed(failure);
            client.stop();
            throw failure;
        }

        if (ticks < 100 || client.gui.overlay() != null
            || (Boolean.getBoolean("rtg.test.workbenchClient") && !(client.gui.screen() instanceof TitleScreen))) {
            return;
        }

        done = true;
        try {
            if (Boolean.getBoolean("rtg.test.workbenchClient")) {
                check(client.level == null && client.getSingleplayerServer() == null, "No world loaded");
            }

            WorkbenchClientCheckRun.begin("Panel key");
            check(WorkbenchClient.PANEL_KEY.getDefaultKey().getValue() == InputConstants.KEY_F7, "F7 default");
            check(Arrays.asList(client.options.keyMappings).contains(WorkbenchClient.PANEL_KEY), "F7 key identity");
            if (Boolean.getBoolean("rtg.test.workbenchClient")) {
                check(WorkbenchClient.PANEL_KEY.isDefault(), "Fresh fixture uses the default panel key");
            }

            WorkbenchClientCheckRun.begin("Commands and profiling");
            for (int i = 0; i < 2; i++) {
                var dispatcher = new CommandDispatcher<CommandSourceStack>();
                NeoForge.EVENT_BUS.post(new RegisterClientCommandsEvent(dispatcher, null));
                check(dispatcher.getRoot().getChild("rtgworkbench") != null, "Panel command rebuilt");
                check(dispatcher.getRoot().getChild("rtgprofilemark").getCommand() != null, "Default marker command");
                String command = "rtgprofilemark several words here";
                var parsed = dispatcher.parse(command, null);
                check(StringArgumentType.getString(parsed.getContext().build(command), "note")
                    .equals("several words here"), "Greedy note parsing");
                check(ClientProfiling.mark(client, "test", this::feedback) == 0, "No-world profiling guard");
            }

            check(messages.equals(List.of("Start a JFR recording in-world first.",
                "Start a JFR recording in-world first.")), "Marker feedback");
            WorkbenchClientLifecycleTest.run(client);
            WorkbenchClientCheckRun.shutdown();
            System.out.println("NEOFORGE WORKBENCH CLIENT PASS");
        }
        catch (Exception | Error e) {
            WorkbenchClientCheckRun.failed(e);
            throw new AssertionError(e);
        }
        finally {
            client.stop();
        }
    }

    private void feedback(Component message) {

        messages.add(message.getString());
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
