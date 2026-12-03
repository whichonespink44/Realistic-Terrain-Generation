package com.whichonespink.rtg.workbench.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;

import com.whichonespink.rtg.workbench.pregeneration.ChunkPregenerator;

/**
 * Removes Overworld chunk, entity and point-of-interest storage so terrain can regenerate.
 *
 * <p>The caller must stop the integrated server and hold exclusive save access first.
 * The save identity and disposable marker are checked before removal. A zero radius means
 * the whole Overworld, not just the centre chunk.</p>
 *
 * <p>Player data and other dimensions are retained. The pregeneration checkpoint is removed
 * so an old job can't resume against the newly applied settings.</p>
 */
public final class OfflineChunkReset {

    public static final String MARKER = "rtg-workbench/disposable.marker";
    /**
     * Persisted radius value meaning the entire RTG Overworld dimension.
     */
    public static final int ALL = 0;

    public static int clear(LevelStorageAccess access, Path expectedRoot, int centreX, int centreZ, int radius) throws IOException {

        if (radius < 0 || radius > 16) {
            throw new IOException("Radius must be All or 1–16 chunks");
        }

        if (Math.abs((long) centreX) + radius > 1_875_000 || Math.abs((long) centreZ) + radius > 1_875_000) {
            throw new IOException("Preview lies outside supported world bounds");
        }

        Path root = access.getLevelPath(LevelResource.ROOT).toRealPath();
        if (!root.equals(expectedRoot.toRealPath())) {
            throw new IOException("Save identity changed");
        }

        Path marker = root.resolve(MARKER);
        if (!Files.isRegularFile(marker) || !marker.toRealPath().startsWith(root)) {
            throw new IOException("Save is not marked disposable");
        }

        // Don't resume a pregeneration job across regenerated settings.
        Files.deleteIfExists(root.resolve(ChunkPregenerator.FILE));
        Path dimension = access.getDimensionPath(Level.OVERWORLD).toRealPath();
        if (!dimension.startsWith(root)) {
            throw new IOException("Dimension path escapes selected save");
        }

        if (radius == ALL) {

            // Validate all chunk-storage targets before removing them. Other save data stays in place.
            var targets = new ArrayList<Path>();
            for (String category : new String[]{"region", "entities", "poi"}) {
                Path folder = dimension.resolve(category);
                if (!Files.exists(folder)) {
                    continue;
                }

                if (Files.isSymbolicLink(folder) || !folder.toRealPath().getParent().equals(dimension)) {
                    throw new IOException("Storage path escapes dimension");
                }

                try (var files = Files.list(folder)) {
                    for (Path file : files.toList()) {
                        if (!file.getFileName().toString().matches("(?:r\\.-?\\d+\\.-?\\d+\\.mca|c\\.-?\\d+\\.-?\\d+\\.mcc)")) {
                            continue;
                        }

                        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file)
                            || !file.toRealPath().getParent().equals(folder.toRealPath())) {
                            throw new IOException("Linked or invalid chunk storage file: " + file);
                        }

                        targets.add(file);
                    }
                }
            }

            for (Path target : targets) {
                Files.delete(target);
            }

            // Whole-dimension removal doesn't count individual chunk records.
            return -1;
        }

        for (String category : new String[]{"region", "entities", "poi"}) {
            Path folder = dimension.resolve(category);
            if (!Files.exists(folder)) {
                continue;
            }

            if (!folder.toRealPath().startsWith(dimension)) {
                throw new IOException("Storage path escapes dimension");
            }

            try (var storage = new RegionFileStorage(new RegionStorageInfo(access.getLevelId(), Level.OVERWORLD, category), folder, true)) {
                for (int z = centreZ - radius; z <= centreZ + radius; z++) {
                    for (int x = centreX - radius; x <= centreX + radius; x++) {
                        var pos = new ChunkPos(x, z);
                        Path region = folder.resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca");
                        if (!Files.exists(region)) {

                            // Don't create empty region files.
                            continue;
                        }

                        if (Files.isSymbolicLink(region) || Files.isSymbolicLink(folder.resolve("c." + x + "." + z + ".mcc"))) {
                            throw new IOException("Linked region/chunk files are not supported");
                        }

                        storage.write(pos, null);
                        if (storage.read(pos) != null) {
                            throw new IOException("Chunk removal did not take effect: " + pos);
                        }
                    }
                }

                storage.flush();
            }
        }

        return (2 * radius + 1) * (2 * radius + 1);
    }
}
