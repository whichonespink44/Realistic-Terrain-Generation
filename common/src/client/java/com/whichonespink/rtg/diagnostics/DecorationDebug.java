package com.whichonespink.rtg.diagnostics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.decoration.region.DecorationRegions;
import com.whichonespink.rtg.decoration.region.RegionGeometry;
import com.whichonespink.rtg.decoration.region.RegionVariant;
import com.whichonespink.rtg.decoration.region.RegionalRecipeExecutor;

/**
 * Supplies cached decoration text without loading chunks or reading generation data on the render thread.
 */
public final class DecorationDebug {

    private static ClientLevel level;
    private static State state = new State();
    private static long nextUpdate;

    public static void clear() {

        level = null;
        state = new State();
        nextUpdate = 0;
    }

    public static String line() {

        var client = Minecraft.getInstance();
        if (!client.gui.hud.getDebugOverlay().showDebugScreen()) {
            return "";
        }

        if (level != client.level) {
            level = client.level;
            state = new State();
            nextUpdate = 0;
        }

        var camera = client.getCameraEntity();
        var server = client.getSingleplayerServer();
        if (level == null || camera == null || server == null || !level.dimension().equals(Level.OVERWORLD)) {
            return "";
        }

        long now = System.nanoTime();
        if (now >= nextUpdate && !state.pending) {
            var pos = camera.blockPosition();
            String biome = level.getBiome(pos).unwrapKey().orElseThrow().identifier().toString();
            if (state.result != null && !state.result.biome().equals(biome)) {
                state.result = null;
            }

            nextUpdate = now + 200_000_000L;
            state.pending = true;
            server.execute(new Query(server, state, biome, pos.getX(), pos.getZ()));
        }

        Result result = state.result;
        if (result == null) {
            return "";
        }

        return result.text();
    }

    private static final class State {

        private volatile boolean pending;
        private volatile Result result;
        // The remaining fields belong exclusively to the server thread.
        private BiomeRecipe recipe;
        private RegionGeometry geometry;
        private String biome;
        private DecorationRegions regions;
        private List<DecorationVariant> variants = List.of();
    }

    private record Result(String biome, int x, int z, String text) {

    }

    private record Query(MinecraftServer server, State state, String biome, int x, int z) implements Runnable {

        @Override
        public void run() {

            try {
                update();
            }
            finally {
                state.pending = false;
            }
        }

        private void update() {

            var world = server.overworld();
            var generator = world.getChunkSource().getGenerator();
            if (!(generator.getBiomeSource() instanceof RtgBiomeSource source)) {
                state.result = new Result(biome, x, z, "");
                return;
            }

            var recipe = RecipeRegistry.book(world, generator).recipe(biome);
            double size = source.creation() == null ? 1 : source.creation().biomeRegionSize();
            var geometry = source.generationPolicies().regionalDecoration().geometry(biome, size);
            boolean changed = state.recipe != recipe || !geometry.equals(state.geometry) || !biome.equals(state.biome);
            if (changed) {
                state.recipe = recipe;
                state.geometry = geometry;
                state.biome = biome;
                state.variants = RegionalRecipeExecutor.eligible(recipe);
                state.regions = null;
                if (state.variants.size() > 1) {
                    var identities = new ArrayList<RegionVariant>();
                    for (var variant : state.variants) {
                        identities.add(variant.region());
                    }

                    state.regions = new DecorationRegions(world.getSeed(), biome, geometry, identities);
                }
            }

            Result previous = state.result;
            if (!changed && previous != null && previous.x() == x && previous.z() == z) {
                return;
            }

            String text = "";
            if (recipe.hasExplicitVariants() && !state.variants.isEmpty()) {
                var description = new StringBuilder("Decoration variant: ");
                if (state.regions == null) {
                    description.append(state.variants.getFirst().name());
                }
                else {
                    var sample = state.regions.sample(x, z);
                    boolean mixed = sample.weights().size() > 1;
                    boolean first = true;
                    for (var variant : state.variants) {
                        double weight = sample.weight(variant.id());
                        if (weight <= 0) {
                            continue;
                        }

                        if (!first) {
                            description.append(" / ");
                        }

                        first = false;
                        description.append(variant.name());
                        if (mixed) {
                            description.append(String.format(Locale.ROOT, " %.1f%%", weight * 100));
                        }
                    }
                }

                text = description.toString();
            }

            state.result = new Result(biome, x, z, text);
        }
    }
}
