package com.whichonespink.rtg.neoforge.test;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.neoforge.NeoForgeClimateAccess;

/**
 * Checks effective climate and synchronization using detached biomes whose initial temperature differs.
 */
public final class NeoForgeClimateTest {

    public static void run(MinecraftServer server) {

        RegistryAccess access = server.registryAccess();
        var ops = RegistryOps.create(JsonOps.INSTANCE, access);
        var source = access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.TAIGA).value();
        var input = Biome.DIRECT_CODEC.encodeStart(ops, source).getOrThrow().getAsJsonObject();
        input.addProperty("temperature", 0.2f);
        var registry = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable());
        var info = new RegistrationInfo(Optional.of(KnownPack.vanilla("core")), Lifecycle.stable());
        for (String name : BiomeClimateOverrides.TEMPERATE_UPLANDS) {
            var biome = Biome.DIRECT_CODEC.parse(ops, input).getOrThrow();
            registry.register(key(name), biome, info);
            biome.modifiableBiomeInfo().applyBiomeModifiers(Holder.direct(biome),
                List.of(new ClimateModifier(name.equals("stony_shore"))), access);
        }

        var untouched = Biome.DIRECT_CODEC.parse(ops, input).getOrThrow();
        registry.register(Biomes.PLAINS, untouched, info);
        registry.freeze();
        var nativeClimate = untouched.getModifiedClimateSettings();
        var first = registry.getOrThrow(key("taiga")).value();
        var modified = first.modifiableBiomeInfo().get();
        var cachedPosition = new BlockPos(1, 319, 0);
        check(first.coldEnoughToSnow(cachedPosition, 63), "cached cold sample before override");
        Object cache = temperatureCache(first);
        check(NeoForgeClimateAccess.read((BiomeColoursAccessor) (Object) first).downfall() == 0.73f,
            "reads modifier-provided climate rather than raw field");
        check(untouched.coldEnoughToSnow(new BlockPos(0, 319, 0), 63), "cold control allows snow");
        BiomeClimateOverrides.apply(registry);
        for (String name : BiomeClimateOverrides.TEMPERATE_UPLANDS) {
            var biome = registry.getOrThrow(key(name)).value();
            var climate = biome.getModifiedClimateSettings();
            check(climate.temperature() == 0.5f, "effective override: " + name);
            var expectedModifier = Biome.TemperatureModifier.NONE;
            if (name.equals("stony_shore")) {
                expectedModifier = Biome.TemperatureModifier.FROZEN;
            }

            check(!climate.hasPrecipitation() && climate.downfall() == 0.73f
                && climate.temperatureModifier() == expectedModifier, "modifier fields retained");
            if (expectedModifier == Biome.TemperatureModifier.NONE) {
                check(!biome.coldEnoughToSnow(new BlockPos(0, 319, 0), 63),
                    "warm override prevents high-altitude snow");
            }
            check(Biome.NETWORK_CODEC.encodeStart(ops, biome).getOrThrow().getAsJsonObject()
                .get("temperature").getAsFloat() == 0.5f, "network encoding uses override");
            check(Biome.DIRECT_CODEC.encodeStart(ops, biome).getOrThrow().getAsJsonObject()
                .get("temperature").getAsFloat() == 0.2f, "original resource serialization retained");
            check(registry.registrationInfo(key(name)).orElseThrow().knownPackInfo().isEmpty(),
                "runtime change requires transmission");
            check(registry.registrationInfo(key(name)).orElseThrow().lifecycle() == info.lifecycle(),
                "registration lifecycle retained");
        }

        check(temperatureCache(first) == cache && first.coldEnoughToSnow(cachedPosition, 63),
            "existing thread-local temperature cache and entries retained");
        check(first.modifiableBiomeInfo().get() == modified, "modifier-owned biome information retains identity");
        check(untouched.getModifiedClimateSettings() == nativeClimate, "unrelated biome retains climate identity");
        check(registry.registrationInfo(Biomes.PLAINS).orElseThrow() == info, "unrelated registration unchanged");
        BiomeClimateOverrides.apply(registry);
        check(first.getModifiedClimateSettings().temperature() == 0.5f, "repeat application retains temperature");
        check(first.modifiableBiomeInfo().get() == modified, "repeat application retains modifier information");
        if (Boolean.getBoolean("rtg.test.climateSync")) {
            var biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.TAIGA).value();
            var climate = biome.getModifiedClimateSettings();
            NeoForgeClimateAccess.write((BiomeColoursAccessor) (Object) biome,
                new Biome.ClimateSettings(climate.hasPrecipitation(), 0.37f, climate.temperatureModifier(),
                    climate.downfall()));
            NeoForgeClimateAccess.synchronize(access.lookupOrThrow(Registries.BIOME));
        }

        System.out.println("RTG_NEOFORGE CLIMATE PASS: effective reads, modifiers, weather, codecs and known packs");
    }

    private static ResourceKey<Biome> key(String name) {

        return ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(name));
    }

    private static void check(boolean condition, String message) {

        NeoForgeRuntimeTest.check(condition, message);
    }

    private static Object temperatureCache(Biome biome) {

        try {
            var field = Biome.class.getDeclaredField("temperatureCache");
            field.setAccessible(true);
            return field.get(biome);
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Temperature cache fixture", exception);
        }
    }

    private record ClimateModifier(boolean frozen) implements BiomeModifier {

        @Override
        public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {

            if (phase == Phase.MODIFY) {
                builder.getClimateSettings().setHasPrecipitation(false);
                builder.getClimateSettings().setDownfall(0.73f);
                if (frozen) {
                    builder.getClimateSettings().setTemperatureModifier(Biome.TemperatureModifier.FROZEN);
                }
            }
        }

        @Override
        public MapCodec<? extends BiomeModifier> codec() {

            throw new UnsupportedOperationException("Detached climate fixture isn't serialized");
        }
    }

    private NeoForgeClimateTest() {

    }
}
