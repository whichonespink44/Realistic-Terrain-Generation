package com.whichonespink.rtg.forge;

import java.util.Optional;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.forge.mixin.ForgeRegistryInfoAccessor;

/**
 * Bridges RTG climate access to Forge's effective biome view without replacing modifier-owned data.
 * Changed registry entries must be sent to clients instead of being reconstructed from a known pack.
 */
public final class ForgeClimateAccess {

    public static Biome.ClimateSettings read(BiomeColoursAccessor access) {

        return ((Biome) (Object) access).getModifiedClimateSettings();
    }

    public static void write(BiomeColoursAccessor access, Biome.ClimateSettings climate) {

        access.rtg$climate(climate);
        ((ForgeBiomeClimate) access).rtg$climateOverride(climate);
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
                ((ForgeRegistryInfoAccessor<Biome>) registry).rtg$registrationInfos().put(key, replacement);
            }
        }
    }

    private ForgeClimateAccess() {

    }
}
