package com.whichonespink.rtg.fabric;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.platform.BuiltinPackRegistration;

/**
 * Registers packs from RTG's Fabric container with their existing activation policies.
 *
 * <p>Fabric retains ownership of pack discovery and ordering. No selected-pack list is changed here,
 * and the adapter doesn't load client classes when registering the server data pack.</p>
 */
public final class FabricBuiltinPackRegistration implements BuiltinPackRegistration {

    @Override
    public boolean optionalDataPack(Identifier id, Component title) {

        return ResourceLoader.registerBuiltinPack(id, FabricLoader.getInstance().getModContainer("rtg").orElseThrow(),
            title, PackActivationType.NORMAL);
    }

    @Override
    public boolean requiredResourcePack(Identifier id, Component title) {

        return ResourceLoader.registerBuiltinPack(id, FabricLoader.getInstance().getModContainer("rtg").orElseThrow(),
            title, PackActivationType.ALWAYS_ENABLED);
    }
}
