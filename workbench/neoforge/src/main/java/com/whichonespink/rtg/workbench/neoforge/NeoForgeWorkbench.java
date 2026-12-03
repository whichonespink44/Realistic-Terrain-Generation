package com.whichonespink.rtg.workbench.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

import com.whichonespink.rtg.workbench.Workbench;
import com.whichonespink.rtg.workbench.diagnostics.ServerProfiling;
import com.whichonespink.rtg.workbench.diagnostics.ShoreAudit;

/**
 * Connects shared authoring tools to NeoForge before server lifecycle events begin.
 * Ticket registration is deferred, while callbacks retain their shared registration order.
 */
@Mod("rtg_workbench")
public final class NeoForgeWorkbench {

    public NeoForgeWorkbench(IEventBus bus) {

        var hooks = NeoForgeWorkbenchServerHooks.INSTANCE;
        Workbench.register(hooks, new TicketRegistration(bus), NeoForgePregenerationTicket::get);
        ShoreAudit.register(hooks);
        ServerProfiling.register(hooks);
    }

    private record TicketRegistration(IEventBus bus) implements Runnable {

        @Override
        public void run() {

            NeoForgePregenerationTicket.register(bus);
        }
    }
}
