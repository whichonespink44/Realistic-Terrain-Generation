package com.whichonespink.rtg.biome.colour;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

import com.mojang.serialization.DynamicOps;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization.PackedRegistryEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.biome.colour.BiomeColours.NativeColours;

/**
 * Supplies the server palette through Minecraft's normal biome registry packets.
 *
 * <p>Only outgoing colour fields are replaced. Live biome objects and registry metadata aren't changed,
 * so an integrated server's client previews can't become another player's palette. Native values remain
 * available through the optional RTG packet for clients with local preferences or grass variation.
 *
 * <p>Prepared colours belong to one biome registry and are released when its server stops. Each connection
 * receives fresh tags, including full data for coloured biomes that the client claims to know already.
 */
public final class ServerBiomeColours {

    private static final Map<Registry<Biome>, Map<Identifier, Colours>> PALETTES =
        Collections.synchronizedMap(new WeakHashMap<>());

    private record Colours(Tag effects, Tag attributes) {

    }

    public static void prepare(RegistryAccess registries, BiomeColourSettings settings,
                               Map<String, NativeColours> nativeColours) {

        var registry = registries.lookupOrThrow(Registries.BIOME);
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var palette = new ColourPalette(settings, ColourOverrides.empty(), ColourOverrides.empty());
        var colours = new HashMap<Identifier, Colours>();
        for (var entry : nativeColours.entrySet()) {
            var resolved = BiomeColours.resolve(entry.getValue(), entry.getKey(), palette);
            Tag effects = BiomeSpecialEffects.CODEC.encodeStart(ops, resolved.effects()).getOrThrow();
            Tag attributes = EnvironmentAttributeMap.NETWORK_CODEC.encodeStart(ops, resolved.attributes()).getOrThrow();
            colours.put(Identifier.parse(entry.getKey()), new Colours(effects, attributes));
        }

        PALETTES.put(registry, Map.copyOf(colours));
    }

    public static void forget(RegistryAccess registries) {

        PALETTES.remove(registries.lookupOrThrow(Registries.BIOME));
    }

    public static BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> wrap(
        DynamicOps<Tag> ops, RegistryAccess registries,
        BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> output) {

        var registry = registries.lookup(Registries.BIOME);
        if (registry.isEmpty()) {
            return output;
        }

        var colours = PALETTES.get(registry.get());
        if (colours == null || colours.isEmpty()) {
            return output;
        }

        return new PaletteOutput(ops, registry.get(), colours, output);
    }

    private record PaletteOutput(DynamicOps<Tag> ops, Registry<Biome> registry,
                                 Map<Identifier, Colours> colours,
                                 BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> output)
        implements BiConsumer<ResourceKey<? extends Registry<?>>, List<PackedRegistryEntry>> {

        @Override
        public void accept(ResourceKey<? extends Registry<?>> key, List<PackedRegistryEntry> entries) {

            if (!key.equals(Registries.BIOME)) {
                output.accept(key, entries);
                return;
            }

            var result = new ArrayList<PackedRegistryEntry>(entries.size());
            for (var entry : entries) {
                var replacement = colours.get(entry.id());
                if (replacement == null) {
                    result.add(entry);
                    continue;
                }

                Tag data;
                if (entry.data().isPresent()) {
                    data = entry.data().get();
                }
                else {

                    // Known-pack entries omit their data. Encode them before replacing the colour fields.
                    var biome = registry.getOrThrow(ResourceKey.create(Registries.BIOME, entry.id())).value();
                    data = Biome.NETWORK_CODEC.encodeStart(ops, biome).getOrThrow();
                }

                var tag = ((CompoundTag) data).copy();
                tag.put("effects", replacement.effects().copy());
                tag.put("attributes", replacement.attributes().copy());
                result.add(new PackedRegistryEntry(entry.id(), Optional.of(tag)));
            }

            output.accept(key, result);
        }
    }

    private ServerBiomeColours() {

    }
}
