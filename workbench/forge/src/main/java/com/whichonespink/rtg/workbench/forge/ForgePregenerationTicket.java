package com.whichonespink.rtg.workbench.forge;

import net.minecraftforge.registries.RegisterEvent;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.TicketType;

import com.whichonespink.rtg.Rtg;

/**
 * Registers the shared loading ticket during Forge's ticket registry event.
 */
public final class ForgePregenerationTicket {

    private static TicketType ticket;

    static void register(RegisterEvent event) {

        event.register(Registries.TICKET_TYPE, Rtg.id("workbench_pregeneration"), ForgePregenerationTicket::create);
    }

    private static TicketType create() {

        ticket = new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);
        return ticket;
    }

    public static TicketType get() {

        if (ticket == null) {
            throw new IllegalStateException("Workbench ticket requested before registry initialization");
        }

        return ticket;
    }

    private ForgePregenerationTicket() {

    }
}
