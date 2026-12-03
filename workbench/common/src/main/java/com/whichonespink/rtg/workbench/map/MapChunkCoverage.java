package com.whichonespink.rtg.workbench.map;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;

import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Finds completed Overworld chunks for the scouting map's coverage overlay.
 *
 * <p>Live chunk events provide an in-memory snapshot. Disk scanning uses region headers to locate
 * candidates, then checks chunk status so partially generated chunks don't count as completed.
 * The scan reads existing data without loading or generating chunks.</p>
 */
public final class MapChunkCoverage {

    private static final Set<Long> LIVE = ConcurrentHashMap.newKeySet();

    public static void register(WorkbenchServerHooks hooks) {

        hooks.stopped(MapChunkCoverage::stopped);
        hooks.chunkLoaded(MapChunkCoverage::loaded);
        hooks.chunkUnloaded(MapChunkCoverage::unloaded);
    }

    private static void stopped(MinecraftServer server) {

        LIVE.clear();
    }

    private static void loaded(ServerLevel level, LevelChunk chunk) {

        if (level.dimension() == Level.OVERWORLD) {
            LIVE.add(chunk.getPos().pack());
        }
    }

    private static void unloaded(ServerLevel level, LevelChunk chunk) {

        if (level.dimension() == Level.OVERWORLD) {
            LIVE.remove(chunk.getPos().pack());
        }
    }

    public static Set<Long> liveSnapshot() {

        return Set.copyOf(LIVE);
    }

    public record Coverage(int minX, int minZ, int width, int height, BitSet full) {

        public boolean contains(int x, int z) {

            int dx = x - minX, dz = z - minZ;
            return dx >= 0 && dz >= 0 && dx < width && dz < height && full.get(dz * width + dx);
        }

        public boolean any(int x0, int z0, int x1, int z1) {

            for (int z = Math.floorDiv(z0, 16); z <= Math.floorDiv(z1, 16); z++) {
                for (int x = Math.floorDiv(x0, 16); x <= Math.floorDiv(x1, 16); x++) {
                    if (contains(x, z)) {
                        return true;
                    }
                }
            }

            return false;
        }
    }

    public static Coverage scan(Path folder, ChunkScanAccess scanner, Set<Long> live, int centreX, int centreZ,
                                int span, BooleanSupplier cancelled) throws Exception {

        int minX = Math.floorDiv(centreX - span / 2, 16), minZ = Math.floorDiv(centreZ - span / 2, 16);
        int maxX = Math.floorDiv(centreX + span / 2 - 1, 16), maxZ = Math.floorDiv(centreZ + span / 2 - 1,
            16), width = maxX - minX + 1;
        var bits = new BitSet(width * (maxZ - minZ + 1));
        for (long key : live) {
            var p = ChunkPos.unpack(key);
            if (p.x() >= minX && p.x() <= maxX && p.z() >= minZ && p.z() <= maxZ) {
                bits.set((p.z() - minZ) * width + p.x() - minX);
            }
        }

        for (int rz = Math.floorDiv(minZ, 32); rz <= Math.floorDiv(maxZ, 32); rz++) {
            for (int rx = Math.floorDiv(minX, 32); rx <= Math.floorDiv(maxX, 32); rx++) {
                check(cancelled);
                Path file = folder.resolve("r." + rx + "." + rz + ".mca");
                if (!Files.isRegularFile(file)) {
                    continue;
                }

                var header = ByteBuffer.allocate(4096);
                try (var channel = FileChannel.open(file, StandardOpenOption.READ)) {
                    while (header.hasRemaining() && channel.read(header) >= 0) {
                    }
                }

                if (header.position() != 4096) {
                    continue;
                }

                header.flip();
                for (int i = 0; i < 1024; i++) {
                    int location = header.getInt(), x = rx * 32 + i % 32, z = rz * 32 + i / 32;
                    if (location == 0 || x < minX || x > maxX || z < minZ || z > maxZ || bits.get(
                        (z - minZ) * width + x - minX)) {
                        continue;
                    }

                    check(cancelled);
                    var visitor = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));

                    // One pending I/O request. Does not load/generate chunks or read full block data.
                    scanner.scanChunk(new ChunkPos(x, z), visitor).get(30, TimeUnit.SECONDS);
                    if (visitor.getResult() instanceof CompoundTag tag && tag.getStringOr("Status", "").equals(
                        "minecraft:full")) {
                        bits.set((z - minZ) * width + x - minX);
                    }
                }
            }
        }

        return new Coverage(minX, minZ, width, maxZ - minZ + 1, bits);
    }

    private static void check(BooleanSupplier cancel) {

        if (cancel.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException();
        }
    }
}
