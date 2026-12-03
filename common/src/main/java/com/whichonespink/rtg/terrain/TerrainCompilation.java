package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.rock.RockSurfaceRules;

/**
 * Compiles terrain JSON into Minecraft density functions and generator settings, together with the
 * registry lookups needed to use them.
 *
 * <p>Compilation creates local density-function and noise registries from the supplied world registries.
 * It replaces RTG's terrain functions and configured surface noises in those local copies, then freezes
 * them before returning the result. It doesn't install replacement registries in the world. Other
 * registry lookups still come from the supplied registry access.
 *
 * <p>{@link TerrainFunctions} supplies the function definitions and {@link TerrainSettingsBuilder}
 * supplies the generator settings. Functions are registered after their dependencies so repeated
 * references share holders rather than expanding into separate copies of the same graph. RTG terrain
 * references must resolve within the generated function map.
 *
 * <p>The result contains definitions, not seeded noise samplers or chunk caches. Callers create their
 * generation state from it. The optional override callback edits the fresh function map before decoding,
 * which lets diagnostic sampling change a recipe without changing saved settings.
 */
public record TerrainCompilation(NoiseGeneratorSettings settings, HolderLookup.Provider provider,
                                 HolderGetter<NormalNoise.NoiseParameters> noises) {

    public static TerrainCompilation compile(RegistryAccess registries, GenerationSettings tuning) throws IOException {

        return compile(registries, tuning, TerrainCompilation::unchanged);
    }

    private static void unchanged(Map<String, JsonElement> functions) {

    }

    public static TerrainCompilation compile(RegistryAccess registries, GenerationSettings tuning,
                                             Consumer<Map<String, JsonElement>> override) throws IOException {

        return compile(registries, tuning, true, override);
    }

    public static TerrainCompilation compile(RegistryAccess registries, GenerationSettings tuning,
                                             boolean protectCaveEntrances) throws IOException {

        return compile(registries, tuning, protectCaveEntrances, TerrainCompilation::unchanged);
    }

    private static TerrainCompilation compile(RegistryAccess registries, GenerationSettings tuning,
                                              boolean protectCaveEntrances,
                                              Consumer<Map<String, JsonElement>> override) throws IOException {

        // Keep a shared graph of holder references rather than expanding repeated functions into trees.
        // The local registry is never installed in the world. Registered noise identities remain unchanged.
        var density = new MappedRegistry<DensityFunction>(Registries.DENSITY_FUNCTION, Lifecycle.stable());
        registries.lookupOrThrow(Registries.DENSITY_FUNCTION).listElements().filter(
                h -> !h.key().identifier().toString().startsWith("rtg:terrain/"))
            .forEach(h -> density.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
        var noises = new MappedRegistry<NormalNoise.NoiseParameters>(Registries.NOISE, Lifecycle.stable());
        registries.lookupOrThrow(Registries.NOISE).listElements().filter(
            h -> !h.key().identifier().toString().startsWith(
                "rtg:mountain_") && !h.key().identifier().toString().startsWith("rtg:surface/")).forEach(
            h -> noises.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
        RockSurfaceRules.noises(tuning.mountain(), tuning.surface().rocks()).forEach(
            (name, json) -> noises.register(ResourceKey.create(Registries.NOISE, Rtg.id(name)),
                NormalNoise.NoiseParameters.DIRECT_CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(),
                RegistrationInfo.BUILT_IN));
        noises.freeze();
        var provider = HolderLookup.Provider.create(Stream.concat(
            registries.listRegistries().filter(
                r -> !r.key().equals(Registries.DENSITY_FUNCTION) && !r.key().equals(Registries.NOISE)),
            Stream.of(density, noises)));
        var ops = RegistryOps.create(JsonOps.INSTANCE, provider);
        var functions = TerrainFunctions.build(tuning);
        override.accept(functions);
        var done = new HashSet<String>();
        for (String name : functions.keySet()) {
            register(name, functions, done, density, ops);
        }

        density.freeze();
        var json = TerrainSettingsBuilder.build(tuning, protectCaveEntrances);
        var settings = NoiseGeneratorSettings.DIRECT_CODEC.parse(ops, json).getOrThrow();
        return new TerrainCompilation(settings, provider, noises);
    }

    private static void register(String name, Map<String, JsonElement> functions, Set<String> done,
                                 MappedRegistry<DensityFunction> registry, RegistryOps<JsonElement> ops) {

        if (done.contains(name)) {
            return;
        }

        var json = functions.get(name);
        if (json == null) {
            throw new IllegalArgumentException("Missing terrain function " + name);
        }

        dependencies(json).forEach(dependency -> register(dependency, functions, done, registry, ops));
        registry.register(ResourceKey.create(Registries.DENSITY_FUNCTION, Rtg.id("terrain/" + name)),
            DensityFunctions.DIRECT_CODEC.parse(ops, json).getOrThrow(), RegistrationInfo.BUILT_IN);
        done.add(name);
    }

    private static Stream<String> dependencies(JsonElement json) {

        if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            String value = json.getAsString();
            return value.startsWith("rtg:terrain/") ? Stream.of(
                value.substring("rtg:terrain/".length())) : Stream.empty();
        }

        if (json.isJsonArray()) {
            return json.getAsJsonArray().asList().stream().flatMap(TerrainCompilation::dependencies);
        }

        if (json.isJsonObject()) {
            var children = Stream.<JsonElement>builder();
            for (var entry : json.getAsJsonObject().entrySet()) {

                // Noise holders belong to a separate registry, even when their paths match terrain functions.
                if (!entry.getKey().equals("noise") && !entry.getKey().equals("type")) {
                    children.add(entry.getValue());
                }
            }

            return children.build().flatMap(TerrainCompilation::dependencies);
        }

        return Stream.empty();
    }

}
