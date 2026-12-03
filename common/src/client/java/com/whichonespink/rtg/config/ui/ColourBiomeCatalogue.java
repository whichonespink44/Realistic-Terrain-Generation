package com.whichonespink.rtg.config.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Builds the biome and mod lists used by the colour editor.
 *
 * <p>Connected registry entries are combined with IDs already present in the colour draft, keeping
 * overrides for unavailable mods accessible. At the title screen, baseline placement definitions stand
 * in for the registry. Biome names use translations where available, while mod names come from Fabric.
 *
 * <p>The catalogue is captured when the colour screen is created. Filtering changes the displayed list,
 * not the stored overrides.
 */
final class ColourBiomeCatalogue {

    private final List<String> biomes = new ArrayList<>();
    private final List<String> mods = new ArrayList<>();

    ColourBiomeCatalogue(Minecraft client, JsonObject root) {

        var ids = new TreeSet<String>();
        if (client.getConnection() != null) {
            for (var holder : client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
                .listElements().toList()) {
                ids.add(holder.key().identifier().toString());
            }
        }
        else {
            ids.addAll(PlacementDefinitions.baseline().biomeIds());
        }

        if (root.has("biomes") && root.get("biomes").isJsonObject()) {
            ids.addAll(root.getAsJsonObject("biomes").keySet());
        }

        biomes.addAll(ids);
        biomes.sort(Comparator.comparing(ColourBiomeCatalogue::biomeName, String.CASE_INSENSITIVE_ORDER));
        var namespaces = new TreeSet<String>();
        for (String id : biomes) {
            if (id.contains(":")) {
                namespaces.add(id.substring(0, id.indexOf(':')));
            }
        }

        if (root.has("namespaces") && root.get("namespaces").isJsonObject()) {
            namespaces.addAll(root.getAsJsonObject("namespaces").keySet());
        }

        mods.addAll(namespaces);
    }

    List<String> biomes() {

        return biomes;
    }

    List<String> mods() {

        return mods;
    }

    List<String> matching(String mod, String query) {

        var matching = new ArrayList<String>();
        String needle = query.strip().toLowerCase(Locale.ROOT);
        for (String id : biomes) {
            if ((mod.isEmpty() || id.startsWith(mod + ":"))
                && (biomeName(id) + " " + id).toLowerCase(Locale.ROOT).contains(needle)) {
                matching.add(id);
            }
        }

        return matching;
    }

    static String biomeName(String id) {

        String simple = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return Component.translatableWithFallback("biome." + id.replace(':', '.'), simple).getString();
    }

    static String modName(String id) {

        if (id.equals("minecraft")) {
            return "Minecraft";
        }

        var container = RtgPlatform.getModInfo(id);
        return container.isPresent() ? container.get().name() : id;
    }
}
