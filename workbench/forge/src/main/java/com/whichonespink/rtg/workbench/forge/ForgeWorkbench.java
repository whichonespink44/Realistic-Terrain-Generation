package com.whichonespink.rtg.workbench.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;

import com.whichonespink.rtg.workbench.Workbench;
import com.whichonespink.rtg.workbench.diagnostics.ServerProfiling;
import com.whichonespink.rtg.workbench.diagnostics.ShoreAudit;

/**
 * Connects shared authoring tools to Forge before server lifecycle events begin.
 */
@Mod("rtg_workbench")
public final class ForgeWorkbench {

    public ForgeWorkbench(FMLJavaModLoadingContext context) {

        var hooks = ForgeWorkbenchServerHooks.INSTANCE;
        Workbench.register(hooks, new TicketRegistration(context), ForgePregenerationTicket::get);
        ShoreAudit.register(hooks);
        ServerProfiling.register(hooks);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeWorkbenchClient.register();
        }
    }

    private record TicketRegistration(FMLJavaModLoadingContext context) implements Runnable {

        @Override
        public void run() {

            RegisterEvent.getBus(context.getModBusGroup()).addListener(ForgePregenerationTicket::register);
        }
    }
}
