package com.whichonespink.rtg.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;

import net.minecraft.core.registries.Registries;

import com.whichonespink.rtg.Rtg;

/**
 * Initializes shared registrations before world resources load.
 */
@Mod("rtg")
public final class ForgeRtg {

    private boolean initialized;

    public ForgeRtg(FMLJavaModLoadingContext context) {

        RegisterEvent.getBus(context.getModBusGroup()).addListener(this::register);
        AddPackFindersEvent.BUS.addListener(ForgeBuiltinPackRegistration::addPacks);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeRtgClient.register(context);
        }
    }

    private void register(RegisterEvent event) {

        // Forge unlocks its feature registry only for this event. Other RTG codec registries remain writable.
        if (!initialized && event.getRegistryKey().equals(Registries.FEATURE)) {
            initialized = true;
            Rtg.initialize();
        }
    }
}
