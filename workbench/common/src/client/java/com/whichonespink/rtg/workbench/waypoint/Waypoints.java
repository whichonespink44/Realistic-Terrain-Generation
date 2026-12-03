package com.whichonespink.rtg.workbench.waypoint;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.settings.WorkbenchSettingsMirror;
import com.whichonespink.rtg.workbench.world.WorkbenchWorldAccess;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Stores seed-based development bookmarks and performs local player waypoint actions.
 *
 * <p>Bookmarks retain dimension, coordinates and facing. Client requests are queued on the
 * integrated server, where world checks, player access and writes take place. Saved books are
 * validated, backed up on replacement and mirrored into Workbench settings.</p>
 *
 * <p>Teleporting uses the stored position and facing. It isn't a terrain search for a new safe
 * destination.</p>
 */
public final class Waypoints {

    public record Waypoint(String id, String name, String dimension, double x, double y, double z, float yaw,
                           float pitch) {

        public Waypoint {

            UUID.fromString(id);
            if (name == null || name.isBlank() || name.length() > 64) {
                throw new IllegalArgumentException("Name must contain 1–64 characters");
            }

            name = name.trim();
            if (dimension == null || Identifier.tryParse(dimension) == null) {
                throw new IllegalArgumentException("Invalid dimension");
            }

            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || Math.abs(
                x) > 29_999_984 || Math.abs(z) > 29_999_984 || Math.abs(y) > 20_000_000
                || !Float.isFinite(yaw) || Math.abs(yaw) > 360 || !Float.isFinite(pitch) || Math.abs(pitch) > 90) {
                throw new IllegalArgumentException("Invalid coordinates or facing (yaw -360–360, pitch -90–90)");
            }
        }
    }

    public record Book(int version, long seed, List<Waypoint> waypoints) {

        public Book {

            if (version != 1 || waypoints == null || waypoints.size() > 256) {
                throw new IllegalArgumentException("Invalid waypoint book (maximum 256)");
            }

            waypoints = List.copyOf(waypoints);
            if (waypoints.stream().map(Waypoint::id).distinct().count() != waypoints.size()) {
                throw new IllegalArgumentException("Duplicate waypoint IDs");
            }
        }
    }

    public record State(Book book, Waypoint here) {

    }

    private static final JsonDocumentFile<Book> FILE = new JsonDocumentFile<>(Book.class, 262144);

    public static Path path(long seed) {

        return RtgPlatform.getConfigDir().resolve("rtg/workbench/waypoints/" + seed + ".json");
    }

    public static Book read(Path path, long seed) throws Exception {

        var book = Files.exists(path) ? FILE.read(path) : new Book(1, seed, List.of());
        if (book.seed() != seed) {
            throw new IllegalStateException("Waypoint file belongs to a different seed");
        }

        return book;
    }

    public static void write(Path path, Book previous, Book next) throws Exception {

        if (previous.seed() != next.seed()) {
            throw new IllegalArgumentException("Waypoint seed changed");
        }

        if (Files.exists(path)) {
            FILE.write(path.resolveSibling(path.getFileName() + ".bak"), previous);
        }

        FILE.write(path, next);
        WorkbenchSettingsMirror.saved(path);
    }

    private static Waypoint capture(ServerPlayer player) {

        return new Waypoint(UUID.randomUUID().toString(), "New waypoint",
            player.level().dimension().identifier().toString(),
            player.getX(), player.getY(), player.getZ(), Mth.wrapDegrees(player.getYRot()), player.getXRot());
    }

    @FunctionalInterface
    private interface Action {

        Book run(MinecraftServer server, ServerPlayer player, Book book) throws Exception;
    }

    private static CompletableFuture<State> onServer(Minecraft client, Action action) {

        var server = client.getSingleplayerServer();
        if (server == null || !WorkbenchWorldAccess.supported(
            server) || server.isPublished() || client.player == null || !RtgPlatform.isDevelopmentEnvironment() || WorldRegeneration.busy()) {
            return CompletableFuture.failedFuture(
                new IllegalStateException("Waypoints require an idle local development world"));
        }

        var uuid = client.player.getUUID();
        var result = new CompletableFuture<State>();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(uuid);
                if (player == null) {
                    throw new IllegalStateException("Player unavailable");
                }

                long seed = server.overworld().getSeed();
                var path = path(seed);
                var before = read(path, seed);
                var after = action.run(server, player, before);
                if (!before.equals(after)) {
                    write(path, before, after);
                }

                result.complete(new State(after, capture(player)));
            }
            catch (Exception e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    public static CompletableFuture<State> read(Minecraft client) {

        return onServer(client, (s, p, b) -> b);
    }

    public static CompletableFuture<State> save(Minecraft client, Waypoint waypoint) {

        return onServer(client, (s, p, b) -> {
            var entries = new ArrayList<>(b.waypoints());
            entries.removeIf(w -> w.id().equals(waypoint.id()));
            entries.add(waypoint);
            entries.sort(
                Comparator.comparing(Waypoint::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Waypoint::id));
            return new Book(1, b.seed(), entries);
        });
    }

    public static CompletableFuture<State> delete(Minecraft client, String id) {

        return onServer(client,
            (s, p, b) -> new Book(1, b.seed(), b.waypoints().stream().filter(w -> !w.id().equals(id)).toList()));
    }

    public static CompletableFuture<State> teleport(Minecraft client, String id) {

        return onServer(client, (s, p, b) -> {
            var w = b.waypoints().stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow(
                () -> new IllegalArgumentException("Waypoint no longer exists"));
            var level = s.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(w.dimension())));
            if (level == null) {
                throw new IllegalArgumentException("Waypoint dimension is unavailable");
            }

            if (w.y() < level.getMinY() || w.y() >= level.getMaxY() || !level.getWorldBorder().isWithinBounds(
                BlockPos.containing(w.x(), w.y(), w.z()))) {
                throw new IllegalArgumentException("Waypoint is outside this dimension's bounds");
            }

            if (!p.teleportTo(level, w.x(), w.y(), w.z(), Set.of(), w.yaw(), w.pitch(), false)) {
                throw new IllegalStateException("Teleport failed");
            }

            p.setDeltaMovement(Vec3.ZERO);
            p.fallDistance = 0;
            return b;
        });
    }
}
