package com.whichonespink.rtg.biome;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;

import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.compat.biolith.BiolithBiomes;
import com.whichonespink.rtg.compat.wilderwild.WilderWildBiomes;

/**
 * Binds placement biome names to holders and builds the biome set exposed to Minecraft.
 *
 * <p>Resolution combines the wrapped source's possible biomes with every biome required by the placement
 * definitions. Required holders come from the supplied registry, or from the wrapped source when no
 * registry is available. A missing required biome fails binding rather than silently choosing a substitute.
 * Vanilla names also receive short aliases for placement lookups.
 *
 * <p>The returned map and set are unmodifiable. The possible-biome set is ordered by full biome ID,
 * with the configured underground variants added last. Minecraft uses biome iteration order when
 * assigning decoration seeds, so changing this order can change generated decorations even when biome
 * selection itself is unchanged.
 */
record ResolvedBiomes(Map<String, Holder<Biome>> biomes, Set<Holder<Biome>> possible) {

    static ResolvedBiomes resolve(BiomeSource fallback, HolderGetter<Biome> registry,
                                  PlacementDefinitions definitions) {

        var out = new LinkedHashMap<String, Holder<Biome>>();
        fallback.possibleBiomes().forEach(h -> h.unwrapKey().ifPresent(k -> out.put(k.identifier().toString(), h)));
        var required = definitions.<Holder<Biome>>bind(id -> {
            var key = ResourceKey.create(Registries.BIOME, Identifier.parse(id));
            return registry == null ? out.get(id) : registry.get(key).orElse(null);
        });
        out.putAll(required);
        if (registry != null) {
            BiolithBiomes.collect(out);
            WilderWildBiomes.collect(out, registry);
        }

        // Minecraft uses biome iteration order to assign decoration seeds.
        var ordered = new LinkedHashSet<Holder<Biome>>();
        var underground = definitions.definition("biome_relationships", BiomeRelationships.class)
            .group("underground_variants");
        var sorted = new TreeMap<>(out);
        for (var entry : sorted.entrySet()) {
            if (!underground.contains(entry.getKey()) && !WilderWildBiomes.cave(entry.getKey())) {
                ordered.add(entry.getValue());
            }
        }

        // Keep established biome iteration order. CaveFeatureOrder also preserves decoration indices.
        for (var entry : sorted.entrySet()) {
            if (underground.contains(entry.getKey()) || WilderWildBiomes.cave(entry.getKey())) {
                ordered.add(entry.getValue());
            }
        }

        var orderedBiomes = Collections.unmodifiableSet(ordered);

        // Bind short vanilla aliases once so biome queries only need a map lookup.
        for (var entry : Map.copyOf(out).entrySet()) {
            if (entry.getKey().startsWith("minecraft:")) {
                out.put(entry.getKey().substring(10), entry.getValue());
            }
        }

        var map = Collections.unmodifiableMap(out);
        return new ResolvedBiomes(map, orderedBiomes);
    }

}
