package com.whichonespink.rtgtest.colour;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

import com.mojang.serialization.Lifecycle;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization.PackedRegistryEntry;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.biome.colour.ColourPalette;
import com.whichonespink.rtg.biome.colour.GrassColourBook;
import com.whichonespink.rtg.biome.colour.ServerBiomeColours;

/**
 * Exercises real registry packing with native, server and local colours in an isolated biome registry.
 */
public final class ServerBiomeColourChecks {

    public static void run(RegistryAccess live) {

        run(live, live.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.SWAMP).value());
        for (var holder : live.lookupOrThrow(Registries.BIOME).listElements().toList()) {
            if (holder.key().identifier().getNamespace().equals("biomesoplenty")) {
                run(live, holder.value());
            }
        }
    }

    private static void run(RegistryAccess live, Biome source) {

        var ops = live.createSerializationContext(NbtOps.INSTANCE);
        var originalTag = Biome.NETWORK_CODEC.encodeStart(ops, source).getOrThrow();
        var biome = Biome.NETWORK_CODEC.parse(ops, originalTag).getOrThrow();
        var nativeColours = BiomeColours.nativeColours(biome);
        var registry = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable());
        var known = KnownPack.vanilla("core");
        var info = new RegistrationInfo(Optional.of(known), Lifecycle.stable());
        registry.register(Biomes.SWAMP, biome, info);
        registry.register(Biomes.PLAINS, Biome.NETWORK_CODEC.parse(ops, originalTag).getOrThrow(), info);
        registry.freeze();
        var access = new RegistryAccess.ImmutableRegistryAccess(List.of(registry)).freeze();
        var colours = new HashMap<String, String>();
        int value = 0x123450;
        for (var field : Field.values()) {
            colours.put(field.key(), String.format("#%06X", value++));
        }

        String id = Biomes.SWAMP.identifier().toString();
        var settings = new BiomeColourSettings(Map.of(), Map.of(id, colours), GrassColourBook.empty());
        var palette = new ColourPalette(settings, ColourOverrides.empty(), ColourOverrides.empty());
        var wanted = BiomeColours.resolve(nativeColours, id, palette);
        var collector = new Collector();
        RegistrySynchronization.packRegistries(ops, access, Set.of(known), collector);
        check(collector.entries.get(Registries.BIOME).getFirst().data().isEmpty(), "Unprepared registry is untouched");
        try {
            ServerBiomeColours.prepare(access, settings, Map.of(id, nativeColours));
            for (var packs : List.of(Set.of(known), Set.<KnownPack>of())) {
                collector.entries.clear();
                RegistrySynchronization.packRegistries(ops, access, packs, collector);
                var entries = collector.entries.get(Registries.BIOME);
                check(entries.size() == 2 && entries.getFirst().id().equals(Biomes.SWAMP.identifier()),
                    "Registry order and IDs stay unchanged");
                var received = Biome.NETWORK_CODEC.parse(ops, entries.getFirst().data().orElseThrow()).getOrThrow();
                check(received.getSpecialEffects().equals(wanted.effects()), "All four biome effect colours arrive");
                for (var attribute : List.of(EnvironmentAttributes.SKY_COLOR, EnvironmentAttributes.FOG_COLOR,
                    EnvironmentAttributes.WATER_FOG_COLOR)) {
                    check(received.getAttributes().get(attribute).equals(wanted.attributes().get(attribute)),
                        "Environment colour survives vanilla decoding: " + attribute);
                }

                var before = ((CompoundTag) originalTag).copy();
                var after = ((CompoundTag) entries.getFirst().data().orElseThrow()).copy();
                before.remove("effects");
                before.remove("attributes");
                after.remove("effects");
                after.remove("attributes");
                check(before.equals(after), "Climate and all non-colour fields are preserved");
                check(entries.get(1).data().isEmpty() == !packs.isEmpty(), "Unchanged biome keeps known-pack handling");
            }

            check(Biome.NETWORK_CODEC.encodeStart(ops, biome).getOrThrow().equals(originalTag),
                "Server sync doesn't mutate live biomes");
            check(registry.registrationInfo(Biomes.SWAMP).orElseThrow().equals(info), "Registry metadata is untouched");

            // A host's temporary preview must not change what a joining LAN player receives.
            var localRules = new ColourOverrides(new ColourOverrides.Scope(Map.of("water", "#ABCDEF"),
                ColourOverrides.GrassOverride.empty()), Map.of(), Map.of());
            var localPalette = new ColourPalette(settings, ColourOverrides.empty(), localRules);
            BiomeColours.apply(biome, id, localPalette);
            collector.entries.clear();
            RegistrySynchronization.packRegistries(ops, access, Set.of(known), collector);
            var packet = collector.entries.get(Registries.BIOME).getFirst().data().orElseThrow();
            var client = Biome.NETWORK_CODEC.parse(ops, packet).getOrThrow();
            check(client.getSpecialEffects().equals(wanted.effects()), "Host preview doesn't leak into LAN palette");
            BiomeColours.installNative(client, nativeColours);
            BiomeColours.apply(client, id, localPalette);
            check((client.getWaterColor() & 0xffffff) == 0xABCDEF, "Explicit local colour wins over server colour");
            var nativeRules = new HashMap<String, String>();
            for (var field : Field.values()) {
                nativeRules.put(field.key(), "NATIVE");
            }

            var localNative = new ColourOverrides(new ColourOverrides.Scope(nativeRules,
                ColourOverrides.GrassOverride.empty()), Map.of(), Map.of());
            BiomeColours.apply(client, id, new ColourPalette(settings, ColourOverrides.empty(), localNative));
            check(client.getSpecialEffects().equals(nativeColours.effects()), "Local Native restores original effects");
            check(client.getAttributes().equals(nativeColours.attributes()), "Local Native restores original attributes");
            BiomeColours.apply(client, id, palette);
            check(client.getSpecialEffects().equals(wanted.effects()), "Cancelling local preview restores server palette");
            BiomeColours.restore(client);
            check(client.getSpecialEffects().equals(nativeColours.effects()), "Disconnect restores native effects");

            // Packet tags aren't shared between connections.
            ((CompoundTag) packet).remove("effects");
            collector.entries.clear();
            RegistrySynchronization.packRegistries(ops, access, Set.of(known), collector);
            check(((CompoundTag) collector.entries.get(Registries.BIOME).getFirst().data().orElseThrow())
                .contains("effects"), "One connection can't mutate the prepared palette");

            var nativeSettings = new BiomeColourSettings(Map.of(), Map.of(id, nativeRules), GrassColourBook.empty());
            ServerBiomeColours.prepare(access, nativeSettings, Map.of(id, nativeColours));
            collector.entries.clear();
            RegistrySynchronization.packRegistries(ops, access, Set.of(known), collector);
            var nativeClient = Biome.NETWORK_CODEC.parse(ops,
                collector.entries.get(Registries.BIOME).getFirst().data().orElseThrow()).getOrThrow();
            check(nativeClient.getSpecialEffects().equals(nativeColours.effects()),
                "Server Native preserves vanilla grass modifiers and optional colours");
        }
        finally {
            BiomeColours.restore(biome);
            ServerBiomeColours.forget(access);
        }

        collector.entries.clear();
        RegistrySynchronization.packRegistries(ops, access, Set.of(known), collector);
        check(collector.entries.get(Registries.BIOME).getFirst().data().isEmpty(), "Server stop removes palette");
    }

    private static final class Collector
        implements BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> {

        private final Map<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> entries = new HashMap<>();

        @Override
        public void accept(ResourceKey<? extends Registry<?>> key, List<PackedRegistryEntry> value) {

            entries.put(key, value);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private ServerBiomeColourChecks() {

    }
}
