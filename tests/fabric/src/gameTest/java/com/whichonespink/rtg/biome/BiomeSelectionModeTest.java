package com.whichonespink.rtg.biome;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Checks biome-source mode detection and the lifetime of its cached mode information.
 *
 * <p>Noise-setting fixtures cover bound markers, unbound holders and unrelated settings.
 * Assertions verify wrapper installation and active, complete and arid flags without generating
 * chunks. ResolvedBiomesTest invokes these checks with the GameTest registries.</p>
 */
final class BiomeSelectionModeTest {

    static void run(GameTestHelper test) throws Exception {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var plains = registry.getOrThrow(Biomes.PLAINS);
        var fallback = new FixedBiomeSource(plains);
        var base = test.getLevel().registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
            .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        for (String prefix : new String[]{"rtg:terrain/", "rtg:baseline_v1/terrain/"}) {
            for (String marker : new String[]{"experiment/profile_signal", "complete/region",
                "complete/arid_region", "unknown"}) {
                var settings = marked(base, prefix + marker);
                boolean active = !marker.equals("unknown");
                boolean complete = marker.startsWith("complete/");
                var source = new RtgBiomeSource(fallback, Holder.direct(settings));
                check(RtgBiomeSource.active(settings) == active && source.active() == active, "Active mode");
                check(RtgBiomeSource.complete(settings) == complete && source.complete() == complete,
                    "Complete mode");
                check(source.aridRegions() == marker.equals("complete/arid_region"), "Arid mode");
                check((RtgBiomeSource.select(fallback, Holder.direct(settings)) instanceof RtgBiomeSource) == active,
                    "Bound marker controls wrapper installation");
                Object cached = cache(source);
                source.active();
                source.complete();
                source.aridRegions();
                check(cache(source) == cached, "Unchanged settings reuse the mode cache");
            }
        }

        for (DensityFunction erosion : new DensityFunction[]{DensityFunctions.constant(0),
            new DensityFunctions.HolderHolder(Holder.direct(DensityFunctions.constant(0)))}) {
            var settings = replace(base, "noiseRouter", replace(base.noiseRouter(), "erosion", erosion));
            check(!RtgBiomeSource.active(settings) && !RtgBiomeSource.complete(settings),
                "Unkeyed erosion functions do not activate RTG selection");
        }

        for (String id : new String[]{"rtg:terrain", "rtg:baseline_v1/terrain", "test:other"}) {
            var holder = unbound(id);
            var selected = RtgBiomeSource.select(fallback, holder);
            check((selected instanceof RtgBiomeSource) == !id.equals("test:other"),
                "Unbound settings use only their identity to install the wrapper");
        }

        var holder = unbound("rtg:terrain");
        var source = new RtgBiomeSource(fallback, holder, registry);
        source.applyWorldSettings(new WorldLayoutSettings(true, "plains"));
        check(source.getNoiseBiome(-1, 4, 9, null) == plains, "Forced biome precedes unbound mode reads");
        var copied = (RtgBiomeSource) RtgBiomeSource.select(source, unbound("test:other"));
        check(copied.getNoiseBiome(1, 2, 3, null) == plains, "Forced wrapper survives inactive settings");
        source.applyWorldSettings(new WorldLayoutSettings(false, "plains"));
        var bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
        bind.setAccessible(true);
        bind.invoke(holder, marked(base, "rtg:terrain/experiment/profile_signal"));
        check(source.active() && !source.complete(), "Deferred mode lookup after binding");
        Object before = cache(source);
        bind.invoke(holder, marked(base, "rtg:terrain/complete/arid_region"));
        check(source.complete() && source.aridRegions() && cache(source) != before,
            "Replacing the settings value refreshes the mode cache");
        check(RtgBiomeSource.select(new RtgBiomeSource(fallback, Holder.direct(base)), Holder.direct(base)) == fallback,
            "Inactive wrapping returns the original fallback");
    }

    static NoiseGeneratorSettings marked(NoiseGeneratorSettings base, String id) throws Exception {

        var marker = Holder.Reference.createStandAlone(new HolderOwner<DensityFunction>() {
        }, ResourceKey.create(Registries.DENSITY_FUNCTION, Identifier.parse(id)));
        return replace(base, "noiseRouter", replace(base.noiseRouter(), "erosion",
            new DensityFunctions.HolderHolder(marker)));
    }

    private static Holder.Reference<NoiseGeneratorSettings> unbound(String id) {

        return Holder.Reference.createStandAlone(new HolderOwner<NoiseGeneratorSettings>() {
        }, ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(id)));
    }

    private static Object cache(RtgBiomeSource source) throws Exception {

        var field = RtgBiomeSource.class.getDeclaredField("modes");
        field.setAccessible(true);
        return field.get(source);
    }

    @SuppressWarnings("unchecked")
    private static <T> T replace(T record, String name, Object replacement) throws Exception {

        var components = record.getClass().getRecordComponents();
        var types = new Class<?>[components.length];
        var values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = components[i].getName().equals(name) ? replacement : components[i].getAccessor().invoke(record);
        }

        return (T) record.getClass().getDeclaredConstructor(types).newInstance(values);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
