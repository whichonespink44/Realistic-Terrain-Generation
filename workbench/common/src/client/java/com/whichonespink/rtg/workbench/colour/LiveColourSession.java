package com.whichonespink.rtg.workbench.colour;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.settings.GenerationSettingsStore;

/**
 * Owns a reversible live preview of biome colours and grass variation.
 *
 * <p>The session starts from source settings and pending edits and retains original client biome effects
 * for cancellation. Edits refresh client tint and render caches without regenerating chunks.</p>
 *
 * <p>Keeping edits updates the in-memory editor state and retains the displayed colours.
 * Apply in Workbench saves source defaults
 * and reloads the world.</p>
 */
final class LiveColourSession {

    final Minecraft client;
    final long seed;
    final IntegratedServer server;
    final Map<String, Biome> biomes = new TreeMap<>();
    final Map<String, BiomeSpecialEffects> original = new HashMap<>(), inherited = new HashMap<>();
    final Set<String> edited = new HashSet<>();
    BiomeColourSettings colours;
    String selected;
    boolean pending, saving;
    long changed, lastRefresh;
    String error = "";

    LiveColourSession(Minecraft c) throws Exception {

        client = c;
        server = c.getSingleplayerServer();
        seed = server.overworld().getSeed();
        GenerationSettingsStore.discardIfClean(seed);
        colours = GenerationSettingsStore.read(seed, server).colours();
        var nativeBiomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
        c.getConnection().registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(h -> {
            String id = h.key().identifier().toString();
            biomes.put(id, h.value());
            original.put(id, h.value().getSpecialEffects());
            inherited.put(id, nativeBiomes.get(h.key()).map(v -> BiomeColours.baseEffects(v.value())).orElse(
                h.value().getSpecialEffects()));
        });
        selected = c.level.getBiome(c.player.blockPosition()).unwrapKey().orElseThrow().identifier().toString();
    }

    // Detached biome avoids mutating render-worker-visible effects or applying RTG's
    // identity-keyed grass preview while sampling the native colour behaviour.
    int nativeColour(BiomeColourSettings.Field field) {

        var biome = biomes.get(selected);
        var effects = inherited.get(selected);
        if (field == BiomeColourSettings.Field.WATER) {
            return effects.waterColor() & 0xffffff;
        }

        var climate = ((BiomeColoursAccessor) (Object) biome).rtg$climate();
        var nativeBiome = new Biome.BiomeBuilder().hasPrecipitation(climate.hasPrecipitation())
            .temperature(climate.temperature()).temperatureAdjustment(climate.temperatureModifier())
            .downfall(climate.downfall()).specialEffects(effects)
            .mobSpawnSettings(biome.getMobSettings()).generationSettings(biome.getGenerationSettings()).build();
        if (field == BiomeColourSettings.Field.FOLIAGE) {
            return nativeBiome.getFoliageColor() & 0xffffff;
        }

        return nativeBiome.getGrassColor(client.player.getX(), client.player.getZ()) & 0xffffff;
    }

    void change(BiomeColourSettings next) {

        if (saving) {
            return;
        }

        colours = next;
        edited.add(selected);
        pending = true;
        changed = System.nanoTime();
    }

    void flush() {

        if (!pending || client.level == null) {
            return;
        }

        for (String id : edited) {
            var b = biomes.get(id);
            ((BiomeColoursAccessor) (Object) b).rtg$effects(inherited.get(id));
            BiomeColours.apply(b, id, colours);
        }

        BiomeColourClient.preview(seed ^ 0x4752415353434F4CL, colours.grassVariation());
        refresh();
        pending = false;
        lastRefresh = System.nanoTime();
    }

    void tick() {

        if (pending && System.nanoTime() - lastRefresh > 500_000_000L) {
            flush();
        }
    }

    void refresh() {

        if (client.level != null) {
            client.level.clearTintCaches();
            client.levelExtractor.allChanged();
        }
    }

    void cancel() {

        for (var e : original.entrySet()) {
            ((BiomeColoursAccessor) (Object) biomes.get(e.getKey())).rtg$effects(e.getValue());
        }

        BiomeColourClient.clearPreview();
        refresh();
    }

    private GenerationSettings merge(GenerationSettings tuning) {

        var result = tuning.colours();
        for (String id : edited) {
            for (var f : new BiomeColourSettings.Field[]{BiomeColourSettings.Field.GRASS, BiomeColourSettings.Field.WATER, BiomeColourSettings.Field.FOLIAGE}) {
                result = result.with(id, f, colours.rule(id, f));
            }

            result = result.grassVariation(result.grassVariation().with(id, colours.grassVariation().get(id)));
        }

        return tuning.withColours(result);
    }

    void save() {

        if (saving) {
            return;
        }

        try {
            GenerationSettings current = GenerationSettingsStore.read(seed, server);
            GenerationSettingsStore.save(seed, merge(current));
            flush();
            BiomeColourClient.acceptPreview();
            LiveColourOverlay.finish();
        }
        catch (Exception exception) {
            error = "Could not retain edits: " + exception.getMessage();
        }
    }
}
