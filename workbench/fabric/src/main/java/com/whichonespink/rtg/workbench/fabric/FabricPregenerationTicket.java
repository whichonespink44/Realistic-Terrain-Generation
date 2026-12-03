package com.whichonespink.rtg.workbench.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.TicketType;

import com.whichonespink.rtg.Rtg;

/**
 * Registers the pregeneration loading ticket during Fabric's writable registry phase.
 * The returned ticket remains the same for every server in this process.
 */
public final class FabricPregenerationTicket {

    private static TicketType ticket;

    public static void register() {

        ticket = Registry.register(BuiltInRegistries.TICKET_TYPE, Rtg.id("workbench_pregeneration"),
            new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING));
    }

    public static TicketType get() {

        return ticket;
    }

    private FabricPregenerationTicket() {

    }
}
