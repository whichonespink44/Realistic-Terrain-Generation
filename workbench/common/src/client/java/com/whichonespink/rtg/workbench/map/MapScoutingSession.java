package com.whichonespink.rtg.workbench.map;

import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;

import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Reuses a terrain sampler and map tile cache for one server and settings identity.
 *
 * <p>The scouting worker owns sampler access and creates it lazily. Invalidation advances a
 * generation counter, so obsolete sessions can't continue sampling or writing valid cache data.
 * Matching requests can reuse the session across map views.</p>
 */
public final class MapScoutingSession {

    public static final Object LOCK = new Object();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static volatile MapScoutingSession current;
    private final Object server;
    private final String identity;
    private final long generation;
    private TerrainSampler sampler;
    private boolean initialized;
    private final Factory factory;
    public final MapTileCache cache;

    private MapScoutingSession(Object server, Path root, String identity, long generation, Factory factory) throws Exception {

        this.server = server;
        this.identity = identity;
        this.generation = generation;
        this.factory = factory;
        cache = new MapTileCache(root, identity, () -> GENERATION.get() == generation);
    }

    public TerrainSampler sampler() {

        if (GENERATION.get() != generation) {
            throw new CancellationException();
        }

        if (!initialized) {
            try {
                sampler = factory.create();
                initialized = true;
            }
            catch (RuntimeException e) {
                throw e;
            }
            catch (Exception e) {
                throw new IllegalStateException("Cannot prepare map sampler", e);
            }
        }

        if (GENERATION.get() != generation) {
            throw new CancellationException();
        }

        return sampler;
    }

    public interface Factory {

        TerrainSampler create() throws Exception;
    }

    public static long generation() {

        return GENERATION.get();
    }

    public static void invalidate() {

        synchronized (LOCK) {
            GENERATION.incrementAndGet();
            current = null;
        }
    }

    public static MapScoutingSession get(Object server, Path root, String identity, long generation, Factory factory) throws Exception {

        var found = current;
        if (found != null && found.server == server && found.identity.equals(identity) && found.generation == generation) {
            return found;
        }

        var created = new MapScoutingSession(server, root, identity, generation, factory);
        synchronized (LOCK) {
            if (GENERATION.get() != generation) {
                throw new CancellationException();
            }

            current = created;
        }

        return created;
    }
}
