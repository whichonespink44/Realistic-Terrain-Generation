package com.whichonespink.rtg.workbench;

import java.util.function.Supplier;

import net.minecraft.server.level.TicketType;

import com.whichonespink.rtg.workbench.diagnostics.CacheDiagnostics;
import com.whichonespink.rtg.workbench.diagnostics.Excavation;
import com.whichonespink.rtg.workbench.diagnostics.PerformanceRecording;
import com.whichonespink.rtg.workbench.map.MapChunkCoverage;
import com.whichonespink.rtg.workbench.nursery.TreeNursery;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;
import com.whichonespink.rtg.workbench.pregeneration.ChunkPregenerator;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldDefaults;

/**
 * Registers Workbench's server-side authoring tools and lifecycle hooks.
 *
 * <p>Loader entrypoints supply the lifecycle hooks and ticket registration. The ticket is
 * registered after nursery hooks and before pregeneration hooks.
 * Client screens and key bindings are registered by WorkbenchClient. The hooks here provide nursery setup,
 * chunk pregeneration, map coverage tracking and cache diagnostics.</p>
 */
public final class Workbench {

    public static void register(WorkbenchServerHooks hooks, Runnable registerTicket, Supplier<TicketType> ticket) {

        PerformanceRecording.start();
        CacheDiagnostics.register(hooks);
        WorkbenchWorldDefaults.register(hooks);
        TreeNursery.register(hooks);
        registerTicket.run();
        ChunkPregenerator.register(hooks, ticket);
        MapChunkCoverage.register(hooks);
        Excavation.register(hooks);
    }

    private Workbench() {

    }
}
