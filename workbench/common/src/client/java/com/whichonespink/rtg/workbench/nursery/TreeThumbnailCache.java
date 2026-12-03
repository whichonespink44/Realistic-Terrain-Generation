package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * One in-flight specimen and a bounded settings-aware cache, scoped to the current world/resources.
 */
public final class TreeThumbnailCache {

    public static final int SIZE = 256;
    private static final ExecutorService RENDERER = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("RTG tree thumbnails").factory());
    private static final Map<Key, Identifier> IMAGES = new LinkedHashMap<>(64, .75f, true);
    private static long nextImage;
    private static final Map<Key, String> FAILURES = new LinkedHashMap<>();
    private static IntegratedServer server;
    private static Object models, registries;
    private static Key active;
    private static CompletableFuture<TreeSpecimenCapture.Snapshot> capture;
    private static TreeSpecimenImage.Preparation preparation;
    private static CompletableFuture<int[]> rendering;

    public record Key(TreeBrushSettings.Variant variant, long seed) {

        public Key {

            variant = variant.weight(50);
        }
    }

    private record Capture(ServerLevel level, BlockPos centre, Key key)
        implements Supplier<TreeSpecimenCapture.Snapshot> {

        @Override
        public TreeSpecimenCapture.Snapshot get() {

            return TreeSpecimenCapture.capture(level, centre, key.variant(),
                (key.variant().minHeight() + key.variant().maxHeight()) / 2, key.seed());
        }
    }

    private record Raster(TreeSpecimenImage.Prepared prepared) implements Supplier<int[]> {

        @Override
        public int[] get() {

            return prepared.rasterise(SIZE);
        }
    }

    public static Identifier image(TreeType tree) {

        return image(defaultKey(tree));
    }

    public static Key defaultKey(TreeType tree) {

        return new Key(TreeBrushSettings.Variant.defaults(tree), TreeSpecimenCapture.SEED);
    }

    public static Identifier image(Key key) {

        return IMAGES.get(key);
    }

    public static String status(TreeType tree) {

        return status(defaultKey(tree));
    }

    public static String status(Key tree) {

        if (FAILURES.containsKey(tree)) {
            return FAILURES.get(tree);
        }

        if (tree.equals(active)) {
            return "Preparing preview...";
        }

        return "Waiting for preview...";
    }

    public static void retry() {

        FAILURES.clear();
    }

    public static void invalidate(Minecraft client) {

        for (Identifier id : IMAGES.values()) {
            client.getTextureManager().release(id);
        }

        IMAGES.clear();
        FAILURES.clear();
        // Capture cleanup must complete; detached results contain no client-owned textures.
        capture = null;
        preparation = null;
        rendering = null;
        active = null;
        server = null;
        models = null;
        registries = null;
    }

    public static void tick(Minecraft client, List<TreeType> visible) {

        List<Key> keys = new ArrayList<>();
        for (TreeType tree : visible) {
            keys.add(defaultKey(tree));
        }

        tickKeys(client, keys);
    }

    public static void tickKeys(Minecraft client, List<Key> visible) {

        if (client.player == null || !client.player.level().dimension().equals(Level.OVERWORLD)) {
            return;
        }

        IntegratedServer current = WorkbenchWorldAccess.requireLocal(client);
        Object currentModels = client.getModelManager().getBlockStateModelSet();
        if (server != current || models != currentModels || registries != current.registryAccess()) {
            invalidate(client);
            server = current;
            models = currentModels;
            registries = current.registryAccess();
        }

        try {
            if (capture != null && capture.isDone()) {
                preparation = new TreeSpecimenImage.Preparation(capture.join());
                capture = null;
            }

            if (preparation != null && preparation.step(client)) {
                rendering = CompletableFuture.supplyAsync(new Raster(preparation.finish()), RENDERER);
                preparation = null;
            }

            if (rendering != null && rendering.isDone()) {
                var pixels = rendering.join();
                Identifier id = Rtg.id("workbench/tree_catalogue/" + Long.toUnsignedString(nextImage++));
                var texture = new DynamicTexture(TreeThumbnailCache::textureName, TreeSpecimenImage.image(pixels, SIZE));
                client.getTextureManager().register(id, texture);
                IMAGES.put(active, id);
                while (IMAGES.size() > 64) {
                    Key oldest = IMAGES.keySet().iterator().next();
                    client.getTextureManager().release(IMAGES.remove(oldest));
                }

                rendering = null;
                active = null;
            }
        }
        catch (RuntimeException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            FAILURES.put(active, cause.getMessage() == null ? "Preview unavailable" : cause.getMessage());
            Rtg.LOGGER.warn("Tree catalogue preview failed for {}", active, cause);
            capture = null;
            preparation = null;
            rendering = null;
            active = null;
        }

        while (FAILURES.size() > 64) {
            FAILURES.remove(FAILURES.keySet().iterator().next());
        }

        if (active != null || client.player == null || WorldRegeneration.busy()) {
            return;
        }

        for (Key tree : visible) {
            if (!IMAGES.containsKey(tree) && !FAILURES.containsKey(tree)) {
                String unavailable = TreePresetLibrary.availability(tree.variant());
                if (unavailable != null) {
                    FAILURES.put(tree, unavailable);
                    continue;
                }

                active = tree;
                capture = current.submit(new Capture(current.overworld(), client.player.blockPosition(), tree));
                break;
            }
        }
    }

    private static String textureName() {

        return "RTG tree catalogue";
    }

    private TreeThumbnailCache() {

    }
}
