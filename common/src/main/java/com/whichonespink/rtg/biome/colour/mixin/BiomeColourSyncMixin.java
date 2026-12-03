package com.whichonespink.rtg.biome.colour.mixin;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import com.mojang.serialization.DynamicOps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization.PackedRegistryEntry;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.repository.KnownPack;

import com.whichonespink.rtg.biome.colour.ServerBiomeColours;

/**
 * Adds the authoritative palette to outgoing biome data without changing the live registry.
 */
@Mixin(RegistrySynchronization.class)
public abstract class BiomeColourSyncMixin {

    @ModifyVariable(method = "packRegistries", at = @At("HEAD"), argsOnly = true)
    private static BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> rtg$colours(
        BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> output,
        DynamicOps<Tag> ops, RegistryAccess registries, Set<KnownPack> knownPacks,
        BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> original) {

        return ServerBiomeColours.wrap(ops, registries, output);
    }
}
