package com.whichonespink.rtg.diagnostics;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionGeometry;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.region.RegionalRegistry;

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
        private RegionalBook book;
        private RegionGeometry geometry;
        private String biome;
        private BiomeRegions regions;
        private List<RegionVariant> variants = List.of();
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

            var book = RegionalRegistry.book(world, generator);
            double size = source.creation() == null ? 1 : source.creation().biomeRegionSize();
            var geometry = source.generationPolicies().regionalBiomes().geometry(biome, size);
            boolean changed = state.book != book || !geometry.equals(state.geometry) || !biome.equals(state.biome);
            if (changed) {
                state.book = book;
                state.geometry = geometry;
                state.biome = biome;
                state.variants = book.eligible(biome);
                state.regions = null;
                if (state.variants.size() > 1) {
                    state.regions = new BiomeRegions(world.getSeed(), biome, geometry, state.variants);
                }
            }

            Result previous = state.result;
            if (!changed && previous != null && previous.x() == x && previous.z() == z) {
                return;
            }

            String text = "";
            if (book.biomes().containsKey(biome) && !state.variants.isEmpty()) {
                var description = new StringBuilder("Regional variant: ");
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
