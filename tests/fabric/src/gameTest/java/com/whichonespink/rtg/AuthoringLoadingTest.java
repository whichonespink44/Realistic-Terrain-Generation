package com.whichonespink.rtg;

import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.DefinitionResolver;
import com.whichonespink.rtg.definition.DefinitionSnapshot;
import com.whichonespink.rtg.generation.noise.ResolvedNoiseSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Checks that world startup resolves authoring layers into the settings used by terrain, surfaces and decorations.
 *
 * <p>Compares live density samples with an independent compilation and checks that invalid definition edits roll back
 * without replacing unrelated settings or rebuilding the terrain graph for surface-only changes.
 */
public final class AuthoringLoadingTest {

    public static void run(MinecraftServer server) {

        try {
            var level = server.overworld();
            var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
            var source = (RtgBiomeSource) generator.getBiomeSource();
            var tuning = source.authoring();
            require(tuning == WorldSettingsSnapshot.applied(server), "Live consumers read the resolved snapshot");
            require(tuning.surface().ground().features().get("minecraft:badlands").cover().threshold() == 45,
                "Native surface setting resolves before generation");
            require(SurfaceRuntime.book(level, generator) == tuning.surface().ground(), "Runtime surface book");
            require(RecipeRegistry.book(level, generator) == tuning.decorations(), "Runtime decoration book");
            require(tuning.decorations().recipe("minecraft:plains").vanillaFirst(), "Partial decoration patch");
            require(
                ((ResolvedNoiseSettings) (Object) generator.generatorSettings().value()).rtg$resolvedNoises() != null,
                "Native RandomState has the compiled noise registry");
            var compiled = TerrainCompilation.compile(server.registryAccess(), tuning,
                source.generationPolicies().features().protectSurfaceFromCarvers());
            var expected = RandomState.create(compiled.settings(), compiled.noises(), level.getSeed());
            var actual = level.getChunkSource().randomState();
            for (int index = 0; index < 200; index++) {
                var point = new DensityFunction.SinglePointContext(index * 37 - 4000, index % 320 - 64,
                    index * -53 + 2000);
                require(Double.doubleToLongBits(expected.router().finalDensity().compute(point))
                        == Double.doubleToLongBits(actual.router().finalDensity().compute(point)),
                    "Runtime density equals independently compiled authoring at " + index);
            }

            var adapter = new AuthoringDefinitions(tuning, server.registryAccess(), false,
                source.generationPolicies().features().protectSurfaceFromCarvers());
            var baseline = new DefinitionSnapshot(adapter.documents());
            var baselineCompilation = adapter.resolve(baseline).compilation();
            require(adapter.resolve(baseline).compilation() == baselineCompilation,
                "Unchanged authoring reuses its resolved terrain graph");
            var resolver = new DefinitionResolver(adapter.documents(), List.of(adapter));
            var origin = new DefinitionResolver.Origin(DefinitionResolver.Tier.PACK, 0, "test:authoring");
            var surface = new DefinitionKey("rtg:surface", "rtg:settings");
            var decoration = new DefinitionKey("rtg:decoration", "rtg:settings");
            var patch = new JsonObject();
            patch.addProperty("minecraft:plains", false);
            require(resolver.apply(origin, "test:partial", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
                surface, "/ground/steppedSnow", patch, null))), "Partial surface edit accepted");
            require(!resolver.apply(origin, "test:atomic", List.of(
                new DefinitionEdit(DefinitionEdit.Action.REPLACE, decoration, "/version", new JsonPrimitive(9), null),
                new DefinitionEdit(DefinitionEdit.Action.REPLACE, surface, "/ground/steppedSnow/minecraft:plains",
                    new JsonPrimitive(true), null))), "Invalid decoration rolls back surface edit as well");
            require(!resolver.apply(origin, "test:typo", List.of(new DefinitionEdit(DefinitionEdit.Action.ADD,
                surface, "/unkown", new JsonPrimitive(1), null))), "Unknown authoring fields reject transaction");
            var invalidBase = new JsonObject();
            var invalidMaterial = new JsonObject();
            invalidMaterial.addProperty("top", "missing:block");
            invalidBase.add("minecraft:plains", invalidMaterial);
            require(!resolver.apply(origin, "test:block", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
                surface, "/ground/base", invalidBase, null))), "Unknown block reference rejects transaction");
            var invalidBiome = new JsonObject();
            invalidBiome.addProperty("missing:biome", true);
            require(!resolver.apply(origin, "test:biome", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
                surface, "/ground/steppedSnow", invalidBiome, null))), "Unknown biome reference rejects transaction");
            var resolved = adapter.resolve(resolver.freeze().definitions());
            require(!resolved.tuning().surface().ground().steppedSnow().get("minecraft:plains"), "Atomic rollback");
            require(resolved.compilation() == baselineCompilation,
                "Runtime-only surface edit does not rebuild the resolved terrain graph");
            require(RecipeBook.GSON.toJsonTree(resolved.tuning().decorations()).equals(
                RecipeBook.GSON.toJsonTree(tuning.decorations())), "Unrelated decoration settings retained");
            require(resolved.tuning().world().equals(tuning.world()), "Creation values preserved");
            require(
                !java.nio.file.Files.exists(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("rtg-workbench/terrain.json")), "New worlds do not freeze a whole resolved snapshot");
            System.out.println("SMOKE PASS: authoring layers, native graph, runtime books and atomic rollback");
        }
        catch (Exception exception) {
            throw new AssertionError("Authoring runtime check failed", exception);
        }
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private AuthoringLoadingTest() {

    }
}
