package com.whichonespink.rtg.workbench.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.TicketType;

/**
 * Registers the same loading ticket when NeoForge opens the ticket registry.
 * The controller resolves its holder only after server startup.
 */
public final class NeoForgePregenerationTicket {

    private static final DeferredRegister<TicketType> REGISTER = DeferredRegister.create(Registries.TICKET_TYPE, "rtg");
    private static final DeferredHolder<TicketType, TicketType> TICKET =
        REGISTER.register("workbench_pregeneration", NeoForgePregenerationTicket::create);

    public static void register(IEventBus bus) {

        REGISTER.register(bus);
    }

    public static TicketType get() {

        return TICKET.get();
    }

    private static TicketType create() {

        return new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);
    }

    private NeoForgePregenerationTicket() {

    }
}
