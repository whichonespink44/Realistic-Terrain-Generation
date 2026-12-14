package com.whichonespink.rtg.generation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsBaseline;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;

/**
 * Checks precedence between bound, saved and resource-based world settings.
 *
 * <p>Temporary world and pack fixtures cover resolved snapshots, authoring files, creation choices
 * and baseline generation identity. Assertions protect existing creation files from rewrites and
 * check when changed world values require terrain compilation.</p>
 */
public final class WorldSettingsTest {

    private static final JsonDocumentFile<GenerationSettings> FILE = new JsonDocumentFile<>(GenerationSettings.class,
        8 * 1024 * 1024);
    private static final JsonDocumentFile<WorldLayoutSettings> CREATION = new JsonDocumentFile<>(WorldLayoutSettings.class, 65536);

    public static void run(GameTestHelper test) throws Exception {

        Path parent = Path.of("tmp/world-settings-checks");
        Files.createDirectories(parent);
        Path root = Files.createTempDirectory(parent, "precedence-");
        var legacy = GenerationSettings.completePreset().withWorld(new WorldLayoutSettings(true, "forest"));
        var cached = GenerationSettings.completePreset().withWorld(new WorldLayoutSettings(true, "desert"));
        check(WorldSettingsSnapshot.applied(root).equals(GenerationSettings.completePreset()),
            "Empty offline defaults");
        FILE.write(root.resolve("rtg-workbench/terrain.json"), legacy);
        check(WorldSettingsSnapshot.applied(root).equals(legacy), "Offline legacy fallback");
        FILE.write(root.resolve("rtg/resolved-authoring.json"), cached);
        check(WorldSettingsSnapshot.applied(root).equals(cached), "Offline resolved cache wins");

        var liveGenerator = generator(test, false);
        var liveSource = (RtgBiomeSource) liveGenerator.getBiomeSource();
        liveSource.bindAuthoring(legacy);
        check(WorldSettingsSnapshot.applied(null, liveGenerator) == legacy,
            "Bound settings are returned by identity without accessing the server or disk");
        liveSource.authoringColours(cached.colours());
        check(WorldSettingsSnapshot.applied(null, liveGenerator) == liveSource.authoring(),
            "Live colour replacement is visible without using an older snapshot");

        Path pack = root.resolve("pack");
        var approved = GenerationSettings.completePreset().withWorld(new WorldLayoutSettings(true, "plains"));
        var bundled = GenerationSettings.completePreset().withWorld(new WorldLayoutSettings(true, "birch_forest"));
        FILE.write(pack.resolve("data/rtg/approved_settings.json"), approved);
        FILE.write(pack.resolve("data/rtg/baseline_v1/approved_settings.json"), bundled);
        var location = new PackLocationInfo("settings-check", Component.literal("settings-check"),
            PackSource.WORLD, Optional.empty());
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA,
            List.of(new PathPackResources(location, pack)))) {
            for (boolean baseline : new boolean[]{false, true}) {
                var generator = generator(test, baseline);
                var source = (RtgBiomeSource) generator.getBiomeSource();
                var choices = new CreationSettings(1.25, 1.5, .2, .75);
                source.creation(choices);
                Path world = Files.createTempDirectory(parent, "world-");
                FILE.write(world.resolve("rtg/resolved-authoring.json"), cached);
                var expected = baseline ? bundled : approved;
                var initial = WorldSettingsBaseline.baseline(world, resources, generator);
                check(initial.equals(expected.withWorld(choices.apply(expected.world()))),
                    "Approved resource identity and selected creation values; offline cache ignored");
                check(CREATION.read(world.resolve("rtg/creation.json")).equals(initial.world()),
                    "Creation values persisted");
                check(source.creation() == choices, "Selected creation settings retained");
                check(Files.exists(world.resolve("rtg/generation-id")) == baseline, "Marker only for baseline");
                if (baseline) {
                    check(Files.readString(world.resolve("rtg/generation-id")).equals("baseline_v1"),
                        "Exact generation identity");
                }

                byte[] creation = Files.readAllBytes(world.resolve("rtg/creation.json"));
                source.creation(new CreationSettings(2, 2, -.2, 2));
                check(WorldSettingsBaseline.baseline(world, resources, generator).equals(initial),
                    "Existing creation values override changed selections");
                check(Arrays.equals(creation, Files.readAllBytes(world.resolve("rtg/creation.json"))),
                    "Existing creation file is not rewritten");
                check(!WorldSettingsBaseline.needsCreationCompilation(world, resources, generator, expected.world()),
                    "Unchanged approved world values need no compilation");
                check(WorldSettingsBaseline.needsCreationCompilation(world, resources, generator, initial.world()),
                    "Changed creation values require compilation");
                FILE.write(world.resolve("rtg-workbench/terrain.json"), legacy);
                check(WorldSettingsBaseline.baseline(world, resources, generator).equals(legacy),
                    "Legacy settings override approved resources and creation values");
                check(!WorldSettingsBaseline.needsCreationCompilation(world, resources, generator, legacy.world()),
                    "Compilation comparison uses legacy settings first");
                check(WorldSettingsBaseline.needsCreationCompilation(world, resources, generator, expected.world()),
                    "Different legacy world values require compilation");
                Path legacyOnly = Files.createTempDirectory(parent, "legacy-");
                FILE.write(legacyOnly.resolve("rtg-workbench/terrain.json"), legacy);
                check(WorldSettingsBaseline.baseline(legacyOnly, resources, generator).equals(legacy),
                    "Legacy path works without creation state");
                check(!Files.exists(legacyOnly.resolve("rtg/creation.json")),
                    "Legacy worlds do not initialise creation settings");
            }
        }

        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of())) {
            var generator = generator(test, false);
            Path empty = Files.createTempDirectory(parent, "missing-resource-");
            var defaults = GenerationSettings.completePreset();
            var result = WorldSettingsBaseline.baseline(empty, resources, generator);
            var choices = WorldgenConfig.current().worldCreation();
            check(result.equals(defaults.withWorld(choices.apply(defaults.world()))),
                "Missing resource uses defaults and current creation choices");
            check(((RtgBiomeSource) generator.getBiomeSource()).creation().equals(choices),
                "Fallback choices are retained on the source");
            check(!WorldSettingsBaseline.needsCreationCompilation(empty, resources, generator, WorldLayoutSettings.defaults()),
                "Missing-resource compilation fallback remains WorldLayoutSettings defaults");
            check(WorldSettingsBaseline.needsCreationCompilation(empty, resources, generator, legacy.world()),
                "Missing-resource changed settings require compilation");
        }
    }

    private static NoiseBasedChunkGenerator generator(GameTestHelper test, boolean baseline) throws Exception {

        var registry = test.getLevel().registryAccess();
        var settings = registry.lookupOrThrow(Registries.NOISE_SETTINGS)
            .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        String id = baseline ? "rtg:baseline_v1/terrain" : "rtg:terrain";
        var holder = Holder.Reference.createStandAlone(new HolderOwner<NoiseGeneratorSettings>() {
        }, ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(id)));
        var bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
        bind.setAccessible(true);
        bind.invoke(holder, settings);
        var biomes = registry.lookupOrThrow(Registries.BIOME);
        var source = new RtgBiomeSource(new FixedBiomeSource(biomes.getOrThrow(Biomes.PLAINS)), holder, biomes);
        return new NoiseBasedChunkGenerator(source, holder);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
