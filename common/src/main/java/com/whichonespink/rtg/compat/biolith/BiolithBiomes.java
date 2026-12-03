package com.whichonespink.rtg.compat.biolith;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.function.Consumer;

import com.mojang.datafixers.util.Pair;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.platform.RtgPlatform;

/**
 * Applies Biolith's direct replacements without delegating RTG geography to vanilla climate placement.
 */
public final class BiolithBiomes {

    private static final Access ACCESS = connect();

    public static boolean available() {

        return ACCESS != null;
    }

    public static boolean ready() {

        if (ACCESS == null) {
            return false;
        }

        try {
            ServerLevel world = (ServerLevel) ACCESS.world.invokeExact();
            return world != null && world.getChunkSource() != null;
        }
        catch (Throwable failure) {
            throw failed(failure);
        }
    }

    @SuppressWarnings("unchecked")
    public static Holder<Biome> replace(int quartX, int quartY, int quartZ, Holder<Biome> original) {

        if (!ready()) {
            return original;
        }

        try {
            return (Holder<Biome>) ACCESS.replace.invokeExact(quartX, quartY, quartZ, original);
        }
        catch (Throwable failure) {
            throw failed(failure);
        }
    }

    public static void collect(Map<String, Holder<Biome>> biomes) {

        if (ACCESS == null) {
            return;
        }

        Consumer<Pair<Climate.ParameterPoint, Holder<Biome>>> collector = new Collector(biomes);
        try {
            ACCESS.collect.invokeExact(collector);
        }
        catch (Throwable failure) {
            throw failed(failure);
        }
    }

    private static Access connect() {

        if (!RtgPlatform.isModLoaded("biolith")) {
            return null;
        }

        try {
            var coordinator = Class.forName("com.terraformersmc.biolith.impl.biome.BiomeCoordinator");
            var placement = Class.forName("com.terraformersmc.biolith.impl.biome.DimensionBiomePlacement");
            Object overworld = coordinator.getField("OVERWORLD").get(null);
            var lookup = MethodHandles.publicLookup();
            var replace = lookup.findVirtual(placement, "getReplacementEntry",
                MethodType.methodType(Holder.class, int.class, int.class, int.class, Holder.class)).bindTo(overworld);
            var collect = lookup.findVirtual(placement, "writeBiomeEntries",
                MethodType.methodType(void.class, Consumer.class)).bindTo(overworld);
            var field = placement.getDeclaredField("world");
            field.setAccessible(true);
            var world = MethodHandles.lookup().unreflectGetter(field).bindTo(overworld);
            return new Access(replace, collect, world);
        }
        catch (ReflectiveOperationException failure) {
            throw failed(failure);
        }
    }

    private static IllegalStateException failed(Throwable failure) {

        return new IllegalStateException("Cannot apply Biolith biome replacements; check the installed Biolith version", failure);
    }

    private record Access(MethodHandle replace, MethodHandle collect, MethodHandle world) {

    }

    private record Collector(Map<String, Holder<Biome>> biomes)
        implements Consumer<Pair<Climate.ParameterPoint, Holder<Biome>>> {

        @Override
        public void accept(Pair<Climate.ParameterPoint, Holder<Biome>> entry) {

            var biome = entry.getSecond();
            biomes.put(biome.unwrapKey().orElseThrow().identifier().toString(), biome);
        }
    }

    private BiolithBiomes() {

    }
}
