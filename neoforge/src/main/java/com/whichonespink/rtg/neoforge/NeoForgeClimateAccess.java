package com.whichonespink.rtg.neoforge;

import java.util.Optional;

import net.neoforged.neoforge.mixins.MappedRegistryAccessor;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;

/**
 * Bridges RTG climate access to NeoForge's effective biome view without replacing modifier-owned data.
 * Changed registry entries must be sent to clients instead of being reconstructed from a known pack.
 */
public final class NeoForgeClimateAccess {

    public static Biome.ClimateSettings read(BiomeColoursAccessor access) {

        return ((Biome) (Object) access).getModifiedClimateSettings();
    }

    public static void write(BiomeColoursAccessor access, Biome.ClimateSettings climate) {

        access.rtg$climate(climate);
        ((NeoForgeBiomeClimate) access).rtg$climateOverride(climate);
    }

    @SuppressWarnings("unchecked")
    public static void synchronize(HolderGetter<Biome> biomes) {

        if (!(biomes instanceof Registry<Biome> registry)) {
            return;
        }

        for (String name : BiomeClimateOverrides.TEMPERATE_UPLANDS) {
            var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(name));
            var biome = registry.getOrThrow(key).value();
            var original = biome.modifiableBiomeInfo().getOriginalBiomeInfo().climateSettings();
            var info = registry.registrationInfo(key);
            if (!biome.getModifiedClimateSettings().equals(original) && info.isPresent()
                && info.get().knownPackInfo().isPresent()) {
                var replacement = new RegistrationInfo(Optional.empty(), info.get().lifecycle());
                ((MappedRegistryAccessor<Biome>) registry).neoforge$getRegistrationInfos().put(key, replacement);
            }
        }
    }

    private NeoForgeClimateAccess() {

    }
}
