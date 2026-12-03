package com.whichonespink.rtg.workbench.pregeneration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import com.google.gson.Gson;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

import com.whichonespink.pinklib.io.AtomicFileWriter;
import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.workbench.platform.WorkbenchServerHooks;

/**
 * Runs a resumable Overworld pregeneration job on the server thread.
 *
 * <p>One loading ticket advances the current target asynchronously. Tick load, memory pressure
 * and unloading can delay the next target. Existing chunks are kept, and the job uses the world's
 * applied generation settings.</p>
 *
 * <p>Checkpoint saves flush chunks before advancing the durable cursor. Pause and cancel finish
 * the pending target before saving. Reopening restores unfinished work as paused rather than
 * starting generation automatically.</p>
 */
public final class ChunkPregenerator {

    public static final int SIDE = 64, TOTAL = SIDE * SIDE, CHECKPOINT = 256;
    public static final String FILE = "rtg-workbench/pregeneration.json";
    private static final Gson GSON = new Gson();
    private static Supplier<TicketType> ticket;
    private static PregenerationAccess access = PregenerationAccess.UNAVAILABLE;
    private static ChunkPregenerator current;

    public record View(String state, String detail, int done, int saved, int side, int minX, int minZ, long seconds,
                       long remainingSeconds, boolean active) {

    }

    private static volatile View view = new View("Idle", "64 x 64 chunks / 1024 x 1024 blocks", 0, 0, 64, 0, 0, 0, -1,
        false);

    private record Journal(int version, long seed, int minX, int minZ, int saved, long millis, String state, int side) {

    }

    private final MinecraftServer server;
    private final Path file;
    private int side = 64;

    private int total() {

        return side * side;
    }

    private int minX, minZ, done, saved, waitTicks, warmup, runStartDone;
    private long elapsed, lastTime, lastLog, runStartElapsed;
    private String state = "Idle", detail = "Ready";
    private boolean running, cancelRequested, memoryHold;
    private CompletableFuture<?> pending;
    private ChunkPos held;
    private final ArrayDeque<ChunkPos> retired = new ArrayDeque<>();

    public static void register(WorkbenchServerHooks hooks, Supplier<TicketType> registeredTicket) {

        ticket = registeredTicket;
        hooks.started(ChunkPregenerator::started);
        hooks.endTick(ChunkPregenerator::tick);
        hooks.stopping(ChunkPregenerator::stopping);
    }

    public static void access(PregenerationAccess value) {

        access = value;
    }

    private static void started(MinecraftServer server) {

        current = new ChunkPregenerator(server);
        current.publish();
    }

    private static void tick(MinecraftServer server) {

        if (current != null && current.server == server) {
            current.tick();
        }
    }

    private static void stopping(MinecraftServer server) {

        if (current != null && current.server == server) {
            current.release();
            current = null;
            view = new View("Idle", "Open a local RTG world", 0, 0, 64, 0, 0, 0, -1, false);
        }
    }

    private ChunkPregenerator(MinecraftServer server) {

        this.server = server;
        file = server.getWorldPath(LevelResource.ROOT).resolve(FILE);
        if (Files.isRegularFile(file)) {
            try {
                var j = GSON.fromJson(Files.readString(file), Journal.class);
                int restoredSide = j.version == 1 ? 64 : j.side;
                if ((j.version != 1 && j.version != 2) || (restoredSide != 64 && restoredSide != 128) || j.seed != server.overworld().getSeed() || j.saved < 0 || j.saved > restoredSide * restoredSide || !validOrigin(
                    j.minX, j.minZ, restoredSide)) {
                    throw new IllegalStateException("Invalid saved job");
                }

                side = restoredSide;
                minX = j.minX;
                minZ = j.minZ;
                done = saved = j.saved;
                elapsed = Math.max(0, j.millis);
                if (j.state.equals("Cancelled")) {
                    state = "Cancelled";
                }
                else if (saved == total()) {
                    state = "Complete";
                }
                else {
                    state = "Paused";
                }

                detail = "Restored saved checkpoint; resume explicitly";
            }
            catch (Exception e) {
                state = "Error";
                detail = "Cannot read saved job: " + e.getMessage();
            }
        }
    }

    public static View view() {

        return view;
    }

    /**
     * Invoked via server.execute. no client thread reads of mutable generation state.
     */
    public static void command(MinecraftServer server, String action, int chunkX, int chunkZ) {

        command(server, action, chunkX, chunkZ, 64);
    }

    public static void command(MinecraftServer server, String action, int chunkX, int chunkZ, int side) {

        if (current == null || current.server != server) {
            return;
        }

        var job = current;
        try {
            if (!access.canCommand(server)) {
                throw new IllegalStateException("Requires a local RTG Overworld with no reload running");
            }

            switch (action) {
                case "Start" -> {
                    if (job.pending != null || job.running || job.state.equals("Pausing") || job.state.equals(
                        "Paused")) {
                        throw new IllegalStateException("Cancel or finish the existing job first");
                    }

                    if (side != 64 && side != 128) {
                        throw new IllegalArgumentException("Choose 64 or 128 chunks");
                    }

                    int x = chunkX - side / 2, z = chunkZ - side / 2;
                    if (!validOrigin(x, z, side) || !server.overworld().getWorldBorder().isWithinBounds(
                        new BlockPos(x * 16, 64, z * 16))
                        || !server.overworld().getWorldBorder().isWithinBounds(
                        new BlockPos((x + side) * 16 - 1, 64, (z + side) * 16 - 1))) {
                        throw new IllegalStateException("Area crosses the world border");
                    }

                    job.side = side;
                    job.minX = x;
                    job.minZ = z;
                    job.done = job.saved = 0;
                    job.elapsed = 0;
                    job.cancelRequested = false;
                    job.write("Paused");
                    job.resume();
                }

                case "Resume" -> {
                    if (!job.state.equals("Paused") || job.pending != null) {
                        throw new IllegalStateException("Job is not ready to resume");
                    }

                    job.resume();
                }

                case "Pause" -> {
                    job.running = false;
                    job.state = "Pausing";
                    job.detail = "Finishing the current chunk, then saving";
                }

                case "Cancel" -> {
                    job.running = false;
                    job.cancelRequested = true;
                    job.state = "Pausing";
                    job.detail = "Finishing the current chunk; generated terrain is kept";
                }

                default -> throw new IllegalArgumentException("Unknown action");
            }
        }
        catch (Exception e) {
            job.detail = e.getMessage();
        }

        job.publish();
    }

    public static boolean validOrigin(int x, int z) {

        return validOrigin(x, z, 64);
    }

    public static boolean validOrigin(int x, int z, int side) {

        return (side == 64 || side == 128) && x >= -1874999 && z >= -1874999 && (long) x + side < 1875000 && (long) z + side < 1875000;
    }

    /**
     * Serpentine order keeps successive targets adjacent, including row changes.
     */
    public static ChunkPos position(int minX, int minZ, int index) {

        return position(minX, minZ, index, 64);
    }

    public static ChunkPos position(int minX, int minZ, int index, int side) {

        if ((side != 64 && side != 128) || index < 0 || index >= side * side) {
            throw new IllegalArgumentException("Invalid progress");
        }

        int row = index / side, col = index % side;
        return new ChunkPos(minX + ((row & 1) == 0 ? col : side - 1 - col), minZ + row);
    }

    private void resume() {

        running = true;
        cancelRequested = false;
        state = "Running";
        detail = "Conservative generation";
        runStartDone = done;
        runStartElapsed = elapsed;
        warmup = 100;
        waitTicks = 0;
        lastTime = System.currentTimeMillis();
    }

    private void tick() {

        if (!running && pending == null && !state.equals("Pausing")) {
            return;
        }

        long now = System.currentTimeMillis();
        if (running && lastTime != 0) {
            elapsed += Math.min(1000, Math.max(0, now - lastTime));
        }

        lastTime = now;
        try {
            var chunks = server.overworld().getChunkSource();
            if (pending != null) {
                if (!pending.isDone()) {
                    publish();
                    return;
                }

                Object result = pending.join();
                pending = null;
                release();
                if (!(result instanceof ChunkResult<?> r) || !r.isSuccess()) {
                    throw new IllegalStateException("Chunk generation did not finish successfully");
                }

                done++;
                waitTicks = server.getAverageTickTimeNanos() > 30_000_000L ? 2 : 0;
            }

            if (state.equals("Pausing") || done == total()) {
                checkpoint();
                running = false;
                if (cancelRequested) {
                    state = "Cancelled";
                }
                else if (done == total()) {
                    state = "Complete";
                }
                else {
                    state = "Paused";
                }

                write(state);
                detail = "Generated chunks kept; resume uses saved settings";
                publish();
                return;
            }

            if (!running) {
                return;
            }

            if (warmup > 0) {
                warmup--;
                detail = "Letting player chunks settle before starting";
                publish();
                return;
            }

            if (waitTicks-- > 0) {
                publish();
                return;
            }

            if (done - saved >= CHECKPOINT) {
                checkpoint();
                waitTicks = 2;
                detail = "Checkpoint saved; allowing unloading to catch up";
                publish();
                return;
            }

            if (access.isPublished(server)) {
                running = false;
                state = "Pausing";
                detail = "Pausing because the world was opened to LAN";
                publish();
                return;
            }

            var runtime = Runtime.getRuntime();
            double used = (runtime.totalMemory() - runtime.freeMemory()) / (double) runtime.maxMemory();
            if (used >= .75) {
                memoryHold = true;
            }
            else if (used < .60) {
                memoryHold = false;
            }

            if (memoryHold) {
                detail = "Waiting for heap headroom (" + (int) (used * 100) + "% used)";
                publish();
                return;
            }

            if (server.getAverageTickTimeNanos() > 45_000_000L) {
                detail = "Waiting for server ticks below 45 ms";
                publish();
                return;
            }

            // Count only our completed FULL targets still held away from players, not the entire
            // player's view-distance/dependency halo. Retain at most 17 positions, never chunks.
            int playerRadius = server.getPlayerList().getViewDistance() + 2;
            retired.removeIf(
                pos -> chunks.getChunkNow(pos.x(), pos.z()) == null || server.overworld().players().stream().anyMatch(
                    p ->
                        Math.abs(p.chunkPosition().x() - pos.x()) <= playerRadius && Math.abs(
                            p.chunkPosition().z() - pos.z()) <= playerRadius));
            if (retired.size() >= 16) {
                detail = "Waiting for pre-generated chunks to unload";
                publish();
                return;
            }

            if (done % 16 == 0 && Files.getFileStore(file.getParent()).getUsableSpace() < 2L * 1024 * 1024 * 1024) {
                running = false;
                state = "Pausing";
                detail = "Low disk space; pausing";
                publish();
                return;
            }

            held = position(minX, minZ, done, side);
            pending = chunks.addTicketAndLoadWithRadius(ticket.get(), held, 0);
            detail = "Generating chunk " + held.x() + ", " + held.z();
        }
        catch (Exception e) {
            release();
            pending = null;
            running = false;
            state = "Error";
            detail = e.toString();
            Rtg.LOGGER.error("Workbench pre-generation stopped", e);
        }

        publish();
    }

    private void release() {

        if (held != null) {
            server.overworld().getChunkSource().removeTicketWithRadius(ticket.get(), held, 0);
            retired.addLast(held);
            held = null;
        }
    }

    private void checkpoint() throws Exception {

        // Flush before advancing the durable cursor. Interrupted work may be revisited, never skipped.
        server.overworld().getChunkSource().save(true);
        saved = done;
        write("Paused");
    }

    private void write(String state) throws Exception {

        AtomicFileWriter.writeUtf8(file,
            GSON.toJson(new Journal(2, server.overworld().getSeed(), minX, minZ, saved, elapsed, state, side)));
    }

    private void publish() {

        if (running && System.currentTimeMillis() - lastLog > 15000) {
            lastLog = System.currentTimeMillis();
            var r = Runtime.getRuntime();
            Rtg.LOGGER.info("RTG pregen done={} saved={} detail={} loaded={} retiring={} heap={} tickMs={}", done,
                saved, detail, server.overworld().getChunkSource().getLoadedChunksCount(), retired.size(),
                (r.totalMemory() - r.freeMemory()) * 100 / r.maxMemory(), server.getAverageTickTimeNanos() / 1000000.0);
        }

        view = new View(state, detail, done, saved, side, minX, minZ, elapsed / 1000,
            done - runStartDone < 16 ? -1 : (elapsed - runStartElapsed) / 1000 * (total() - done) / (done - runStartDone),
            running || pending != null || state.equals("Pausing"));
    }
}
