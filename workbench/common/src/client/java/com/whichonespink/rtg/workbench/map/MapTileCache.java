package com.whichonespink.rtg.workbench.map;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.concurrent.CancellationException;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

import com.whichonespink.rtg.biome.placement.helper.ClimateBoundary;

/**
 * Caches scouting samples in sparse tiles on the worker thread and on disk.
 *
 * <p>World and settings identity separate cache directories. Samples snap to a fixed world grid
 * so nearby views can reuse them. Memory and disk retention are bounded, and validity checks
 * stop obsolete or interrupted work.</p>
 *
 * <p>Tile files contain biome and terrain samples, not Minecraft chunks. They can be rebuilt
 * from the sampler.</p>
 */
public final class MapTileCache {

    public static final int VERSION = 1, SIDE = 32, MAX_TILES = 128;
    private static final String SAMPLING_REVISION = ClimateBoundary.ENABLED ? "shore-foothill-1-cool" : "shore-foothill-1";
    private static final long DISK_LIMIT = 256L * 1024 * 1024;
    private static final String DIRECTORY = "rtg-map-cache";
    private static final MapTerrain.Family[] FAMILIES = MapTerrain.Family.values();

    private record TileKey(int spacing, int x, int z) {

    }

    private static final class Tile {

        final BiomeMapData.Sample[] samples = new BiomeMapData.Sample[SIDE * SIDE];
        boolean dirty;
    }

    private final Path directory;
    private final LinkedHashMap<TileKey, Tile> tiles = new LinkedHashMap<>(16, .75f, true);
    private final BooleanSupplier valid;
    public long hits, misses, reads;

    public MapTileCache(Path world, String identity, BooleanSupplier valid) throws Exception {

        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
            (VERSION + ":" + SAMPLING_REVISION + ":" + identity).getBytes(
                StandardCharsets.UTF_8)));
        directory = world.toAbsolutePath().normalize().resolve(DIRECTORY).resolve(hash);
        this.valid = valid;
    }

    public static int spacing(int span, int size) {

        return Math.max(1, Integer.highestOneBit(Math.max(1, span / size)));
    }

    public static int coordinate(int centre, int span, int size, int cell) {

        int step = spacing(span, size);
        double point = centre - span / 2.0 + (cell + .5) * span / size;
        return (int) Math.floor(point / step) * step + step / 2;
    }

    private void check() {

        if (!valid.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException();
        }
    }

    private Path file(TileKey key) {

        return directory.resolve(key.spacing + "_" + key.x + "_" + key.z + ".bin");
    }

    public BiomeMapData.Sample sample(int spacing, int x, int z,
                                      BiFunction<Integer, Integer, BiomeMapData.Sample> calculate) throws IOException {

        check();
        int gx = Math.floorDiv(x, spacing), gz = Math.floorDiv(z, spacing);
        var key = new TileKey(spacing, Math.floorDiv(gx, SIDE), Math.floorDiv(gz, SIDE));
        var tile = tiles.get(key);
        if (tile == null) {
            tile = read(key);
            tiles.put(key, tile);
            if (tiles.size() > MAX_TILES) {
                var oldest = tiles.entrySet().iterator().next();
                write(oldest.getKey(), oldest.getValue());
                tiles.remove(oldest.getKey());
            }
        }

        int index = Math.floorMod(gz, SIDE) * SIDE + Math.floorMod(gx, SIDE);
        var value = tile.samples[index];
        if (value != null) {
            hits++;
            return value;
        }

        value = calculate.apply(x, z);
        if (value == null) {
            return null;
        }

        check();
        tile.samples[index] = value;
        tile.dirty = true;
        misses++;
        return value;
    }

    private Tile read(TileKey key) {

        var tile = new Tile();
        Path path = file(key);
        if (!Files.isRegularFile(path)) {
            return tile;
        }

        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            if (in.readInt() != VERSION) {
                throw new IOException("Cache version");
            }

            int paletteSize = in.readUnsignedShort();
            if (paletteSize > SIDE * SIDE) {
                throw new IOException("Cache palette");
            }

            var names = new ArrayList<String>();
            for (int i = 0; i < paletteSize; i++) {
                names.add(in.readUTF());
            }

            int count = in.readInt();
            if (count < 0 || count > SIDE * SIDE) {
                throw new IOException("Cache count");
            }

            var palette = new HashMap<String, String>();
            for (int i = 0; i < count; i++) {
                int slot = in.readUnsignedShort();
                int id = in.readUnsignedShort();
                if (id >= names.size()) {
                    throw new IOException("Cache palette ID");
                }

                String name = names.get(id);
                float height = in.readFloat();
                int family = in.readUnsignedByte();
                if (slot >= SIDE * SIDE || tile.samples[slot] != null || name.length() > 256 || !Float.isFinite(
                    height) || family >= FAMILIES.length) {
                    throw new IOException("Cache sample");
                }

                tile.samples[slot] = new BiomeMapData.Sample(palette.computeIfAbsent(name, n -> n), height,
                    FAMILIES[family]);
            }

            if (in.read() != -1) {
                throw new IOException("Trailing cache data");
            }

            reads++;
            return tile;
        }
        catch (IOException e) {
            return new Tile();
        }
    }

    private void write(TileKey key, Tile tile) throws IOException {

        if (!tile.dirty) {
            return;
        }

        check();

        // Invalidation and atomic publication use one lock. stale work cannot resurrect a cleared cache.
        synchronized (MapScoutingSession.LOCK) {
            check();
            Files.createDirectories(directory);
            var target = file(key);
            var temp = Files.createTempFile(directory, "tile-", ".tmp");
            try {
                try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))) {
                    out.writeInt(VERSION);
                    var palette = new LinkedHashMap<String, Integer>();
                    for (var sample : tile.samples) {
                        if (sample != null) {
                            palette.computeIfAbsent(sample.biome(), n -> palette.size());
                        }
                    }

                    out.writeShort(palette.size());
                    for (var name : palette.keySet()) {
                        out.writeUTF(name);
                    }

                    int count = 0;
                    for (var s : tile.samples) {
                        if (s != null) {
                            count++;
                        }
                    }

                    out.writeInt(count);
                    for (int i = 0; i < tile.samples.length; i++) {
                        var s = tile.samples[i];
                        if (s == null) {
                            continue;
                        }

                        out.writeShort(i);
                        out.writeShort(palette.get(s.biome()));
                        out.writeFloat(s.height());
                        out.writeByte(s.family().ordinal());
                    }
                }

                check();
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                tile.dirty = false;
            }
            finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    public void flush() throws IOException {

        for (var e : tiles.entrySet()) {
            write(e.getKey(), e.getValue());
        }

        trim();
    }

    private void trim() throws IOException {

        Path root = directory.getParent();
        if (!Files.isDirectory(root)) {
            return;
        }

        try (var walk = Files.walk(root)) {
            var files = walk.filter(
                p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) && p.toString().endsWith(".bin")).sorted(
                Comparator.comparingLong(p -> {
                    try {
                        return Files.getLastModifiedTime(p).toMillis();
                    }
                    catch (IOException e) {
                        return 0;
                    }
                })).toList();
            long total = 0;
            for (var p : files) {
                total += Files.size(p);
            }

            for (var p : files) {
                if (total <= DISK_LIMIT) {
                    break;
                }

                check();
                long length = Files.size(p);
                Files.deleteIfExists(p);
                total -= length;
            }
        }
    }

    public static void clearDisk(Path world) throws IOException {

        Path base = world.toAbsolutePath().normalize(), target = base.resolve(DIRECTORY).normalize();
        if (!target.startsWith(base) || !target.getParent().equals(base)) {
            throw new IOException("Invalid map cache path");
        }

        synchronized (MapScoutingSession.LOCK) {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }

            try (var walk = Files.walk(target)) {
                for (var path : walk.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
