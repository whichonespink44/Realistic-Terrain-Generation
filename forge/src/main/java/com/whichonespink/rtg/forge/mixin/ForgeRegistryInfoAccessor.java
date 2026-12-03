package com.whichonespink.rtg.forge.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.resources.ResourceKey;

/**
 * Allows runtime climate changes to opt out of known-pack reconstruction on clients.
 */
@Mixin(MappedRegistry.class)
public interface ForgeRegistryInfoAccessor<T> {

    @Accessor("registrationInfos")
    Map<ResourceKey<T>, RegistrationInfo> rtg$registrationInfos();
}
