package com.whichonespink.rtg.workbench.forge.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.diagnostics.ClientProfiling;

/**
 * Checks client registration and option recovery without opening user worlds.
 */
public final class ForgeWorkbenchClientTest {

    private int ticks;
    private boolean done;
    private final List<String> messages = new ArrayList<>();

    public ForgeWorkbenchClientTest() {

        if (Boolean.getBoolean("rtg.workbench.inworld")) {
            ClientTickEvent.Post.BUS.addListener(new ForgeWorkbenchInWorldTest()::tick);
        }
        else {
            WorkbenchClientCheckRun.initialise();
            ClientTickEvent.Post.BUS.addListener(this::tick);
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
                RegisterClientCommandsEvent.BUS.post(new RegisterClientCommandsEvent(dispatcher, null));
                check(dispatcher.getRoot().getChild("rtgworkbench") != null, "Panel command rebuilt");
                check(dispatcher.getRoot().getChild("rtgprofilemark").getCommand() != null, "Default marker command");
                String command = "rtgprofilemark several words here";
                var parsed = dispatcher.parse(command, null);
                check(StringArgumentType.getString(parsed.getContext().build(command), "note")
                    .equals("several words here"), "Greedy note parsing");
                check(ClientProfiling.mark(client, "test", this::feedback) == 0, "No-world profiling guard");
            }

            check(messages.equals(List.of("Enable Performance diagnostics in Workbench and restart first.",
                "Enable Performance diagnostics in Workbench and restart first.")), "Marker feedback");
            WorkbenchClientLifecycleTest.run(client);
            WorkbenchClientCheckRun.shutdown();
            System.out.println("FORGE WORKBENCH CLIENT PASS");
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
